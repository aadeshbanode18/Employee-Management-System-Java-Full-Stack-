package com.aadesh.ems.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Reads request fields and collects every validation error before reporting them together. */
final class Input {
    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private final Map<?, ?> data;
    private final Map<String, String> errors = new LinkedHashMap<>();

    Input(Map<?, ?> data) {
        this.data = data;
    }

    String text(String field, int maxLength) {
        if (!(data.get(field) instanceof String raw) || raw.strip().isEmpty()) {
            error(field, "This field is required.");
            return null;
        }
        String value = raw.strip();
        if (value.length() > maxLength) {
            error(field, "Use at most " + maxLength + " characters.");
        } else if (value.chars().anyMatch(Character::isISOControl)) {
            error(field, "Remove line breaks and other control characters.");
        }
        return value;
    }

    String email(String field) {
        String value = text(field, 100);
        if (value != null && !EMAIL.matcher(value).matches()) {
            error(field, "Enter a valid email address.");
        }
        return value;
    }

    <E extends Enum<E>> E choice(String field, Class<E> type) {
        Object raw = data.get(field);
        for (E option : type.getEnumConstants()) {
            if (option.name().equals(raw)) {
                return option;
            }
        }
        error(field, "Choose a value from the list.");
        return null;
    }

    long wholeNumber(String field, long min, long max) {
        if (!(data.get(field) instanceof BigDecimal number)) {
            error(field, "Enter a number.");
        } else if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
            error(field, "Enter a value from " + min + " to " + max + ".");
        } else if (number.stripTrailingZeros().scale() > 0) {
            error(field, "Enter a whole number.");
        } else {
            return number.longValueExact();
        }
        return 0;
    }

    LocalDate date(String field, LocalDate min, LocalDate max) {
        if (data.get(field) instanceof String raw && DATE.matcher(raw).matches()) {
            try {
                LocalDate value = LocalDate.parse(raw);
                if (value.isBefore(min) || value.isAfter(max)) {
                    error(field, "Choose a date from " + min + " to " + max + ".");
                }
                return value;
            } catch (DateTimeParseException ignored) {
                // for example 2026-02-30
            }
        }
        error(field, "Enter a valid date.");
        return null;
    }

    void error(String field, String message) {
        errors.putIfAbsent(field, message);
    }

    void check() {
        if (!errors.isEmpty()) {
            throw new ApiException(400, "Please correct the highlighted fields.", errors);
        }
    }
}
