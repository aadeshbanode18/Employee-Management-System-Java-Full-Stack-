package com.aadesh.ems.service;

import java.util.Map;

/** An error that is safe to show to the user, with the matching HTTP status code. */
public class ApiException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final int status;
    private final transient Map<String, String> fields;

    public ApiException(int status, String message) {
        this(status, message, Map.of());
    }

    public ApiException(int status, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.fields = fields;
    }

    public int status() {
        return status;
    }

    /** Field name to error message, empty unless input validation failed. */
    public Map<String, String> fields() {
        return fields;
    }
}
