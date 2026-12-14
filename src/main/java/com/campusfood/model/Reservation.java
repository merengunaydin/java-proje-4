package com.campusfood.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * A student's claim on some portions of a {@link FoodItem}.
 * The pickup code is shown to the student and checked by staff at the counter.
 */
public class Reservation implements Serializable {

    private static final long serialVersionUID = 1L;

    private int id;
    private final int foodItemId;
    private final String foodName;
    private final String cafeteria;
    private final int studentId;
    private final String studentName;
    private final int quantity;
    private final LocalDateTime reservedAt;
    private final String pickupCode;
    private ReservationStatus status;

    public Reservation(int id, int foodItemId, String foodName, String cafeteria, int studentId,
                       String studentName, int quantity, LocalDateTime reservedAt,
                       String pickupCode, ReservationStatus status) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be positive");
        }
        this.id = id;
        this.foodItemId = foodItemId;
        this.foodName = foodName;
        this.cafeteria = cafeteria;
        this.studentId = studentId;
        this.studentName = studentName;
        this.quantity = quantity;
        this.reservedAt = Objects.requireNonNull(reservedAt);
        this.pickupCode = pickupCode;
        this.status = Objects.requireNonNull(status);
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        if (this.id != 0 && this.id != id) {
            throw new IllegalStateException("Reservation id is already assigned");
        }
        this.id = id;
    }

    public int getFoodItemId() {
        return foodItemId;
    }

    public String getFoodName() {
        return foodName;
    }

    public String getCafeteria() {
        return cafeteria;
    }

    public int getStudentId() {
        return studentId;
    }

    public String getStudentName() {
        return studentName;
    }

    public int getQuantity() {
        return quantity;
    }

    public LocalDateTime getReservedAt() {
        return reservedAt;
    }

    public String getPickupCode() {
        return pickupCode;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void setStatus(ReservationStatus status) {
        this.status = Objects.requireNonNull(status);
    }

    @Override
    public String toString() {
        return "Reservation#" + id + " " + quantity + "x " + foodName + " for " + studentName
                + " (" + status + ")";
    }
}
