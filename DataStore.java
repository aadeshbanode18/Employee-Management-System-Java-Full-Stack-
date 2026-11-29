package com.aadesh.ems.store;

import com.aadesh.ems.json.Json;
import com.aadesh.ems.model.Department;
import com.aadesh.ems.model.Employee;
import com.aadesh.ems.model.EmployeeStatus;
import com.aadesh.ems.model.LeaveRequest;
import com.aadesh.ems.model.LeaveStatus;
import com.aadesh.ems.model.LeaveType;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saves the application data in one JSON file. */
public class DataStore {
    private final Path file;

    public DataStore(Path file) {
        this.file = file.toAbsolutePath();
    }

    /** @throws IllegalStateException if the file exists but cannot be read. It is never overwritten. */
    public State load() {
        if (Files.notExists(file)) {
            return State.empty();
        }
        try {
            Map<?, ?> root = (Map<?, ?>) Json.parse(Files.readString(file, StandardCharsets.UTF_8));
            State state = State.empty();
            for (Object item : (List<?>) root.get("employees")) {
                Map<?, ?> m = (Map<?, ?>) item;
                Employee e = new Employee(number(m, "id"), text(m, "firstName"), text(m, "lastName"),
                        text(m, "email"), Department.valueOf(text(m, "department")), text(m, "jobTitle"),
                        number(m, "salary"), LocalDate.parse(text(m, "joiningDate")),
                        EmployeeStatus.valueOf(text(m, "status")));
                require(state.employees().put(e.id(), e) == null, "duplicate employee id");
            }
            for (Object item : (List<?>) root.get("leaves")) {
                Map<?, ?> m = (Map<?, ?>) item;
                LeaveRequest l = new LeaveRequest(number(m, "id"), number(m, "employeeId"),
                        LeaveType.valueOf(text(m, "type")), LocalDate.parse(text(m, "startDate")),
                        LocalDate.parse(text(m, "endDate")), text(m, "reason"),
                        LeaveStatus.valueOf(text(m, "status")));
                require(state.employees().containsKey(l.employeeId()), "leave for a missing employee");
                require(state.leaves().put(l.id(), l) == null, "duplicate leave id");
            }
            long nextEmployee = number(root, "nextEmployeeId");
            long nextLeave = number(root, "nextLeaveId");
            require(state.employees().keySet().stream().allMatch(id -> id < nextEmployee), "bad nextEmployeeId");
            require(state.leaves().keySet().stream().allMatch(id -> id < nextLeave), "bad nextLeaveId");
            return state.withNextEmployeeId(nextEmployee).withNextLeaveId(nextLeave);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot read the data file " + file + " (" + e.getMessage()
                    + "). Fix or move the file, then start again.", e);
        }
    }

    /** Writes a temporary file first so that a crash cannot leave a half-written data file. */
    public void save(State state) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("nextEmployeeId", state.nextEmployeeId());
        root.put("nextLeaveId", state.nextLeaveId());
        root.put("employees", state.employees().values().stream().map(Employee::toMap).toList());
        root.put("leaves", state.leaves().values().stream().map(LeaveRequest::toMap).toList());
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "ems", ".tmp");
            try {
                Files.writeString(temp, Json.write(root), StandardCharsets.UTF_8);
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save the data file " + file, e);
        }
    }

    private static long number(Map<?, ?> map, String key) {
        return ((BigDecimal) map.get(key)).longValueExact();
    }

    private static String text(Map<?, ?> map, String key) {
        String value = (String) map.get(key);
        require(value != null, "missing " + key);
        return value;
    }

    private static void require(boolean condition, String problem) {
        if (!condition) {
            throw new IllegalArgumentException(problem);
        }
    }
}
