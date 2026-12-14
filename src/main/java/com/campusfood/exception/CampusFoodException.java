package com.campusfood.exception;

/**
 * Base class of all checked, business-level errors in the system. The server turns
 * these into error responses whose message is shown to the user as-is, so messages
 * must be short and understandable.
 */
public class CampusFoodException extends Exception {

    private static final long serialVersionUID = 1L;

    public CampusFoodException(String message) {
        super(message);
    }

    public CampusFoodException(String message, Throwable cause) {
        super(message, cause);
    }
}
