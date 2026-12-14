package com.campusfood.exception;

/** Thrown when a student asks for more portions than are left. */
public class InsufficientQuantityException extends ReservationException {

    private static final long serialVersionUID = 1L;

    private final int requested;
    private final int available;

    public InsufficientQuantityException(String foodName, int requested, int available) {
        super(available == 0
                ? "Sorry, '" + foodName + "' has just been fully reserved"
                : "Only " + available + " portion(s) of '" + foodName + "' left, you asked for " + requested);
        this.requested = requested;
        this.available = available;
    }

    public int getRequested() {
        return requested;
    }

    public int getAvailable() {
        return available;
    }
}
