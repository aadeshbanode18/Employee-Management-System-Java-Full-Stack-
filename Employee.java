package com.aadesh.ems.model;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

public record Employee(long id, String firstName, String lastName, String email, Department department,
                       String jobTitle, long salary, LocalDate joiningDate, EmployeeStatus status) {

    public String fullName() {
        return firstName + " " + lastName;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("firstName", firstName);
        map.put("lastName", lastName);
        map.put("email", email);
        map.put("department", department.name());
        map.put("jobTitle", jobTitle);
        map.put("salary", salary);
        map.put("joiningDate", joiningDate.toString());
        map.put("status", status.name());
        return map;
    }
}
