package com.campusfood.exception;

/** Thrown when a student tries to reserve food whose expiration time has passed. */
public class FoodExpiredException extends ReservationException {

    private static final long serialVersionUID = 1L;

    public FoodExpiredException(String foodName) {
        super("'" + foodName + "' has expired and can no longer be reserved");
    }
}
