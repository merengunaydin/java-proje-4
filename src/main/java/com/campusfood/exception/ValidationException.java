package com.campusfood.exception;

/** Thrown when user input (a form field, a request parameter) is invalid. */
public class ValidationException extends CampusFoodException {

    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
