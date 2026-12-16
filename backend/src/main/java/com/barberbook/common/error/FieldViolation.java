package com.barberbook.common.error;

/** One failed validation rule, for example field "durationMinutes", message "must be greater than 0". */
public record FieldViolation(String field, String message) {
}
