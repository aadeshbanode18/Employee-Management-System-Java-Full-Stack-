package com.aadesh.ems.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

public record LeaveRequest(long id, long employeeId, LeaveType type, LocalDate startDate, LocalDate endDate,
                           String reason, LeaveStatus status) {

    /** Calendar days, counting both the first and the last day. */
    public long days() {
        return ChronoUnit.DAYS.between(startDate, endDate) + 1;
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public boolean overlaps(LocalDate start, LocalDate end) {
        return !end.isBefore(startDate) && !start.isAfter(endDate);
    }

    public LeaveRequest withStatus(LeaveStatus newStatus) {
        return new LeaveRequest(id, employeeId, type, startDate, endDate, reason, newStatus);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("employeeId", employeeId);
        map.put("type", type.name());
        map.put("startDate", startDate.toString());
        map.put("endDate", endDate.toString());
        map.put("reason", reason);
        map.put("status", status.name());
        return map;
    }
}
