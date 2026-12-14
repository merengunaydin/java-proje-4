package com.campusfood.exception;

/** Thrown when a login fails or a request is sent without being logged in. */
public class AuthenticationException extends CampusFoodException {

    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(message);
    }
}
