package com.campusfood.model;

/** Life cycle of a reservation. */
public enum ReservationStatus {
    /** Reserved by the student, waiting to be picked up. */
    ACTIVE("Waiting for pickup"),
    /** The student picked up the food; confirmed by cafeteria staff. */
    COLLECTED("Collected"),
    /** Cancelled by the student; the portions went back to the pool. */
    CANCELLED("Cancelled");

    private final String displayName;

    ReservationStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** Active and collected reservations both count as "shared" food. */
    public boolean countsAsShared() {
        return this != CANCELLED;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
