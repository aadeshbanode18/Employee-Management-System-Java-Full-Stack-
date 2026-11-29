package com.aadesh.ems.store;

import com.aadesh.ems.model.Employee;
import com.aadesh.ems.model.LeaveRequest;

import java.util.Map;
import java.util.TreeMap;

/** Everything the application stores. Copy it before changing it. */
public record State(Map<Long, Employee> employees, Map<Long, LeaveRequest> leaves,
                    long nextEmployeeId, long nextLeaveId) {

    public static State empty() {
        return new State(new TreeMap<>(), new TreeMap<>(), 1, 1);
    }

    public State copy() {
        return new State(new TreeMap<>(employees), new TreeMap<>(leaves), nextEmployeeId, nextLeaveId);
    }

    public State withNextEmployeeId(long id) {
        return new State(employees, leaves, id, nextLeaveId);
    }

    public State withNextLeaveId(long id) {
        return new State(employees, leaves, nextEmployeeId, id);
    }
}
