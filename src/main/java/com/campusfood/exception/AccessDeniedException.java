package com.campusfood.exception;

/** Thrown when a logged-in user tries an action their role does not allow. */
public class AccessDeniedException extends CampusFoodException {

    private static final long serialVersionUID = 1L;

    public AccessDeniedException(String message) {
        super(message);
    }
}
