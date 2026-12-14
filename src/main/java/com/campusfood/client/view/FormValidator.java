package com.campusfood.client.view;

import com.campusfood.exception.ValidationException;

import java.time.LocalDateTime;

/**
 * Client-side input checks. They give the user immediate feedback; the server
 * repeats every check, because a client can never be trusted.
 */
public final class FormValidator {

    private FormValidator() {
    }

    public static String requireText(String value, String field, int min, int max) throws ValidationException {
        String v = value == null ? "" : value.trim();
        if (v.length() < min) {
            throw new ValidationException(min <= 1 ? field + " is required"
                    : field + " must be at least " + min + " characters");
        }
        if (v.length() > max) {
            throw new ValidationException(field + " must be at most " + max + " characters");
        }
        return v;
    }

    public static String requirePattern(String value, String regex, String message) throws ValidationException {
        String v = value == null ? "" : value.trim();
        if (!v.matches(regex)) {
            throw new ValidationException(message);
        }
        return v;
    }

    public static int requireRange(int value, int min, int max, String field) throws ValidationException {
        if (value < min || value > max) {
            throw new ValidationException(field + " must be between " + min + " and " + max);
        }
        return value;
    }

    public static LocalDateTime requireFuture(LocalDateTime time, String field) throws ValidationException {
        if (time == null) {
            throw new ValidationException(field + " is required");
        }
        if (!time.isAfter(LocalDateTime.now())) {
            throw new ValidationException(field + " must be in the future");
        }
        return time;
    }
}
