package com.campusfood.model;

import com.campusfood.exception.ReservationException;

/**
 * Something whose portions can be reserved by students.
 * <p>
 * {@link FoodItem} is the implementation used in this project, but the interface
 * keeps the reservation logic independent of food, so the same service could later
 * be used to share other campus resources (e.g. lunch boxes, packaged snacks).
 */
public interface Reservable {

    /** @return how many portions can still be reserved */
    int getAvailableQuantity();

    /** @return true if at least one portion can be reserved right now */
    boolean isReservable();

    /**
     * Takes {@code quantity} portions out of the available pool.
     *
     * @throws ReservationException if the quantity is invalid, there are not enough
     *                              portions, or the item can no longer be reserved
     */
    void reserve(int quantity) throws ReservationException;

    /** Puts {@code quantity} portions back into the pool (e.g. after a cancellation). */
    void release(int quantity);

    /** Convenience check that does not modify the object. */
    default boolean canReserve(int quantity) {
        return isReservable() && quantity > 0 && quantity <= getAvailableQuantity();
    }
}
