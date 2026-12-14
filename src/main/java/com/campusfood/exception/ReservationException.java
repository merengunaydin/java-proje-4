package com.campusfood.exception;

/** Thrown when a reservation cannot be made, cancelled or completed. */
public class ReservationException extends CampusFoodException {

    private static final long serialVersionUID = 1L;

    public ReservationException(String message) {
        super(message);
    }

    public ReservationException(String message, Throwable cause) {
        super(message, cause);
    }
}
