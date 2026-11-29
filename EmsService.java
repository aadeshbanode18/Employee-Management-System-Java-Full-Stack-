package com.aadesh.ems.service;

import com.aadesh.ems.model.Department;
import com.aadesh.ems.model.Employee;
import com.aadesh.ems.model.EmployeeStatus;
import com.aadesh.ems.model.LeaveRequest;
import com.aadesh.ems.model.LeaveStatus;
import com.aadesh.ems.model.LeaveType;
import com.aadesh.ems.store.DataStore;
import com.aadesh.ems.store.State;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Business rules. Every public method is synchronized so that concurrent requests
 * cannot create duplicate ids, duplicate emails or overlapping leave.
 * A change is saved to disk first and only then becomes visible.
 */
public class EmsService {
    public static final long MAX_SALARY = 100_000_000L;
    public static final int MAX_LEAVE_DAYS = 60;

    private final DataStore store;
    private final Clock clock;
    private State state;

    public EmsService(DataStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
        this.state = store.load();
    }

    // ───────────── employees ─────────────

    public synchronized List<Map<String, Object>> listEmployees(String query, String department, String status) {
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        Department wantedDepartment = filter(department, Department.class, "department");
        EmployeeStatus wantedStatus = filter(status, EmployeeStatus.class, "status");
        return state.employees().values().stream()
                .filter(e -> wantedDepartment == null || e.department() == wantedDepartment)
                .filter(e -> wantedStatus == null || e.status() == wantedStatus)
                .filter(e -> needle.isEmpty() || (e.fullName() + "\n" + e.email() + "\n" + e.jobTitle())
                        .toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing((Employee e) -> e.fullName().toLowerCase(Locale.ROOT))
                        .thenComparingLong(Employee::id))
                .map(Employee::toMap)
                .toList();
    }

    public synchronized Map<String, Object> getEmployee(long id) {
        return requireEmployee(id).toMap();
    }

    public synchronized Map<String, Object> createEmployee(Map<?, ?> data) {
        State next = state.copy();
        Employee employee = readEmployee(next.nextEmployeeId(), data);
        next.employees().put(employee.id(), employee);
        commit(next.withNextEmployeeId(employee.id() + 1));
        return employee.toMap();
    }

    public synchronized Map<String, Object> updateEmployee(long id, Map<?, ?> data) {
        requireEmployee(id);
        State next = state.copy();
        Employee employee = readEmployee(id, data);
        next.employees().put(id, employee);
        commit(next);
        return employee.toMap();
    }

    /** Deleting an employee also deletes that employee's leave requests. */
    public synchronized void deleteEmployee(long id) {
        requireEmployee(id);
        State next = state.copy();
        next.employees().remove(id);
        next.leaves().values().removeIf(leave -> leave.employeeId() == id);
        commit(next);
    }

    // ───────────── leave ─────────────

    public synchronized List<Map<String, Object>> listLeaves(String status) {
        LeaveStatus wanted = filter(status, LeaveStatus.class, "status");
        return state.leaves().values().stream()
                .filter(l -> wanted == null || l.status() == wanted)
                .sorted(Comparator.comparingLong(LeaveRequest::id).reversed())
                .map(this::describe)
                .toList();
    }

    public synchronized Map<String, Object> createLeave(Map<?, ?> data) {
        Input input = new Input(data);
        if (data.get("employeeId") == null) {
            input.error("employeeId", "Choose an employee.");
        }
        long employeeId = input.wholeNumber("employeeId", 1, 999_999_999);
        LeaveType type = input.choice("type", LeaveType.class);
        LocalDate min = LocalDate.of(2000, 1, 1);
        LocalDate max = LocalDate.of(2100, 12, 31);
        LocalDate start = input.date("startDate", min, max);
        LocalDate end = input.date("endDate", min, max);
        String reason = input.text("reason", 200);

        Employee employee = state.employees().get(employeeId);
        if (employee == null) {
            input.error("employeeId", "Choose an existing employee.");
        } else if (employee.status() != EmployeeStatus.ACTIVE) {
            input.error("employeeId", "Only active employees can request leave.");
        }
        if (start != null && end != null) {
            if (end.isBefore(start)) {
                input.error("endDate", "The end date cannot be before the start date.");
            } else if (end.toEpochDay() - start.toEpochDay() + 1 > MAX_LEAVE_DAYS) {
                input.error("endDate", "One request can cover at most " + MAX_LEAVE_DAYS + " days.");
            }
        }
        input.check();

        boolean overlapping = state.leaves().values().stream()
                .anyMatch(l -> l.employeeId() == employeeId && l.status() != LeaveStatus.REJECTED
                        && l.overlaps(start, end));
        if (overlapping) {
            throw new ApiException(409, "This employee already has pending or approved leave on those dates.");
        }
        State next = state.copy();
        LeaveRequest leave = new LeaveRequest(next.nextLeaveId(), employeeId, type, start, end, reason,
                LeaveStatus.PENDING);
        next.leaves().put(leave.id(), leave);
        commit(next.withNextLeaveId(leave.id() + 1));
        return describe(leave);
    }

    /** Approves or rejects a pending request. A decision cannot be changed afterwards. */
    public synchronized Map<String, Object> decideLeave(long id, Map<?, ?> data) {
        LeaveRequest leave = state.leaves().get(id);
        if (leave == null) {
            throw new ApiException(404, "Leave request not found.");
        }
        Input input = new Input(data);
        LeaveStatus decision = input.choice("status", LeaveStatus.class);
        if (decision == LeaveStatus.PENDING) {
            input.error("status", "Choose APPROVED or REJECTED.");
        }
        input.check();
        if (leave.status() != LeaveStatus.PENDING) {
            throw new ApiException(409, "This request has already been decided.");
        }
        if (decision == LeaveStatus.APPROVED
                && requireEmployee(leave.employeeId()).status() != EmployeeStatus.ACTIVE) {
            throw new ApiException(409, "Leave cannot be approved for an inactive employee.");
        }
        State next = state.copy();
        LeaveRequest updated = leave.withStatus(decision);
        next.leaves().put(id, updated);
        commit(next);
        return describe(updated);
    }

    // ───────────── dashboard ─────────────

    public synchronized Map<String, Object> dashboard() {
        LocalDate today = LocalDate.now(clock);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalEmployees", state.employees().size());
        result.put("activeEmployees", state.employees().values().stream()
                .filter(e -> e.status() == EmployeeStatus.ACTIVE).count());
        result.put("pendingLeaves", state.leaves().values().stream()
                .filter(l -> l.status() == LeaveStatus.PENDING).count());
        result.put("onLeaveToday", state.leaves().values().stream()
                .filter(l -> l.status() == LeaveStatus.APPROVED && l.covers(today))
                .filter(l -> state.employees().get(l.employeeId()).status() == EmployeeStatus.ACTIVE)
                .count());
        result.put("departments", Arrays.stream(Department.values()).map(d -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("department", d.name());
            row.put("count", state.employees().values().stream().filter(e -> e.department() == d).count());
            return row;
        }).toList());
        return result;
    }

    /** Fictional records so that the first run is not an empty screen. */
    public synchronized void addSampleData() {
        if (!state.employees().isEmpty()) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        List<Map<String, Object>> people = new ArrayList<>();
        people.add(sample("Asha", "Sample", Department.ENGINEERING, "Software Engineer", 700000, today.minusDays(400)));
        people.add(sample("Ravi", "Demo", Department.HR, "HR Executive", 520000, today.minusDays(250)));
        people.add(sample("Meera", "Example", Department.FINANCE, "Accounts Analyst", 610000, today.minusDays(120)));
        people.add(sample("Kabir", "Test", Department.SALES, "Sales Associate", 480000, today.minusDays(60)));
        people.forEach(this::createEmployee);
        Map<String, Object> leave = new LinkedHashMap<>();
        leave.put("employeeId", java.math.BigDecimal.ONE);
        leave.put("type", LeaveType.CASUAL.name());
        leave.put("startDate", today.plusDays(7).toString());
        leave.put("endDate", today.plusDays(8).toString());
        leave.put("reason", "Sample leave request");
        createLeave(leave);
    }

    private static Map<String, Object> sample(String first, String last, Department department, String title,
                                              long salary, LocalDate joined) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("firstName", first);
        map.put("lastName", last);
        map.put("email", (first + "." + last).toLowerCase(Locale.ROOT) + "@example.com");
        map.put("department", department.name());
        map.put("jobTitle", title);
        map.put("salary", java.math.BigDecimal.valueOf(salary));
        map.put("joiningDate", joined.toString());
        map.put("status", EmployeeStatus.ACTIVE.name());
        return map;
    }

    // ───────────── helpers ─────────────

    private Employee readEmployee(long id, Map<?, ?> data) {
        Input input = new Input(data);
        String firstName = input.text("firstName", 50);
        String lastName = input.text("lastName", 50);
        String email = input.email("email");
        Department department = input.choice("department", Department.class);
        String jobTitle = input.text("jobTitle", 80);
        long salary = input.wholeNumber("salary", 0, MAX_SALARY);
        LocalDate joiningDate = input.date("joiningDate", LocalDate.of(1970, 1, 1),
                LocalDate.now(clock).plusYears(1));
        EmployeeStatus status = input.choice("status", EmployeeStatus.class);
        input.check();
        boolean taken = state.employees().values().stream()
                .anyMatch(e -> e.id() != id && e.email().equalsIgnoreCase(email));
        if (taken) {
            throw new ApiException(409, "Another employee already uses this email.",
                    Map.of("email", "This email is already in use."));
        }
        return new Employee(id, firstName, lastName, email, department, jobTitle, salary, joiningDate, status);
    }

    private Employee requireEmployee(long id) {
        Employee employee = state.employees().get(id);
        if (employee == null) {
            throw new ApiException(404, "Employee not found.");
        }
        return employee;
    }

    private Map<String, Object> describe(LeaveRequest leave) {
        Map<String, Object> map = leave.toMap();
        map.put("employeeName", state.employees().get(leave.employeeId()).fullName());
        map.put("days", leave.days());
        return map;
    }

    private static <E extends Enum<E>> E filter(String value, Class<E> type, String name) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        for (E option : type.getEnumConstants()) {
            if (option.name().equals(value)) {
                return option;
            }
        }
        throw new ApiException(400, "Unknown " + name + " filter.");
    }

    private void commit(State next) {
        store.save(next);
        state = next;
    }
}
