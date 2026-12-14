package com.campusfood.model;

import com.campusfood.exception.FoodExpiredException;
import com.campusfood.exception.InsufficientQuantityException;
import com.campusfood.exception.ReservationException;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

/**
 * A batch of unused food that a cafeteria shares with students.
 * <p>
 * All state-changing methods are {@code synchronized}: several client threads on the
 * server may try to reserve portions of the same item at the same moment, and the
 * check "enough portions left?" plus the decrement must happen as one atomic step,
 * otherwise more portions could be handed out than exist.
 */
public class FoodItem implements Reservable, Serializable {

    private static final long serialVersionUID = 1L;

    /** Fairness rule: one student may hold at most this many portions of one item. */
    public static final int MAX_PORTIONS_PER_STUDENT = 5;

    private int id;
    private final String name;
    private final String description;
    private final FoodCategory category;
    private final String cafeteria;
    private final int staffId;
    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;

    /** Total portions offered so far (initial quantity plus later additions). */
    private int totalQuantity;
    private int availableQuantity;
    private FoodStatus status;

    /** Constructor for a brand new item that is not stored yet. */
    public FoodItem(String name, String description, FoodCategory category, int quantity,
                    String cafeteria, int staffId, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this(0, name, description, category, quantity, quantity, cafeteria, staffId,
                createdAt, expiresAt, FoodStatus.AVAILABLE);
    }

    /** Full constructor, used when an item is loaded from the database. */
    public FoodItem(int id, String name, String description, FoodCategory category,
                    int totalQuantity, int availableQuantity, String cafeteria, int staffId,
                    LocalDateTime createdAt, LocalDateTime expiresAt, FoodStatus status) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Food name must not be empty");
        }
        if (availableQuantity < 0 || totalQuantity < availableQuantity) {
            throw new IllegalArgumentException("Invalid quantity values");
        }
        this.id = id;
        this.name = name.trim();
        this.description = description == null ? "" : description.trim();
        this.category = Objects.requireNonNull(category, "category");
        this.totalQuantity = totalQuantity;
        this.availableQuantity = availableQuantity;
        this.cafeteria = Objects.requireNonNull(cafeteria, "cafeteria");
        this.staffId = staffId;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.status = Objects.requireNonNull(status, "status");
    }

    /** Copy constructor used to take a consistent snapshot (see {@link #snapshot()}). */
    private FoodItem(FoodItem other) {
        this(other.id, other.name, other.description, other.category, other.totalQuantity,
                other.availableQuantity, other.cafeteria, other.staffId, other.createdAt,
                other.expiresAt, other.status);
    }

    // ------------------------------------------------------------------ Reservable

    @Override
    public synchronized int getAvailableQuantity() {
        return availableQuantity;
    }

    @Override
    public synchronized boolean isReservable() {
        return status == FoodStatus.AVAILABLE && availableQuantity > 0
                && !isExpired(LocalDateTime.now());
    }

    @Override
    public synchronized void reserve(int quantity) throws ReservationException {
        if (quantity <= 0) {
            throw new ReservationException("Quantity must be at least 1");
        }
        if (isExpired(LocalDateTime.now())) {
            status = FoodStatus.EXPIRED;
            throw new FoodExpiredException(name);
        }
        if (status != FoodStatus.AVAILABLE && status != FoodStatus.SOLD_OUT) {
            throw new ReservationException("'" + name + "' is no longer offered (" + status + ")");
        }
        if (quantity > availableQuantity) {
            throw new InsufficientQuantityException(name, quantity, availableQuantity);
        }
        availableQuantity -= quantity;
        if (availableQuantity == 0) {
            status = FoodStatus.SOLD_OUT;
        }
    }

    @Override
    public synchronized void release(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        if (status == FoodStatus.REMOVED) {
            return; // the item was withdrawn by staff, nothing to give back
        }
        availableQuantity = Math.min(totalQuantity, availableQuantity + quantity);
        if (status == FoodStatus.EXPIRED || isExpired(LocalDateTime.now())) {
            status = FoodStatus.EXPIRED; // portions come back too late: counted as wasted
        } else if (availableQuantity > 0) {
            status = FoodStatus.AVAILABLE;
        }
    }

    // ------------------------------------------------------------- staff actions

    /**
     * Sets the number of portions that can still be reserved. Raising the number
     * means the cafeteria added more portions; lowering it means some were used up.
     */
    public synchronized void updateAvailableQuantity(int newQuantity) {
        if (newQuantity < 0) {
            throw new IllegalArgumentException("Quantity cannot be negative");
        }
        if (status == FoodStatus.REMOVED || status == FoodStatus.EXPIRED) {
            throw new IllegalStateException("Cannot change the quantity of an item that is " + status);
        }
        if (isExpired(LocalDateTime.now())) { // expired, but the background check has not run yet
            throw new IllegalStateException("Cannot change the quantity of an item that has expired");
        }
        totalQuantity = Math.max(totalQuantity + (newQuantity - availableQuantity), newQuantity);
        availableQuantity = newQuantity;
        status = newQuantity == 0 ? FoodStatus.SOLD_OUT : FoodStatus.AVAILABLE;
    }

    public synchronized void markExpired() {
        if (status != FoodStatus.REMOVED) {
            status = FoodStatus.EXPIRED;
        }
    }

    public synchronized void markRemoved() {
        status = FoodStatus.REMOVED;
    }

    // ------------------------------------------------------------------- queries

    public boolean isExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    /** @return time left until the food expires (never negative) */
    public Duration timeUntilExpiry(LocalDateTime now) {
        Duration d = Duration.between(now, expiresAt);
        return d.isNegative() ? Duration.ZERO : d;
    }

    /**
     * Case-insensitive search in name, cafeteria and description. It does not depend on
     * the computer's language: with a Turkish locale {@code "SIMIT".toLowerCase()} gives
     * "sımıt", which would not find "Simit". All forms of i (I, ı, İ, i) count as the same letter.
     */
    public boolean matchesSearch(String query) {
        String q = fold(query == null ? "" : query.trim());
        return q.isEmpty() || fold(name).contains(q) || fold(cafeteria).contains(q) || fold(description).contains(q);
    }

    private static String fold(String s) {
        return s.replace('İ', 'i').replace('I', 'i').replace('ı', 'i').toLowerCase(Locale.ROOT);
    }

    /** @return portions already given to students */
    public synchronized int getReservedQuantity() {
        return totalQuantity - availableQuantity;
    }

    /** @return an independent copy taken while holding the lock */
    public synchronized FoodItem snapshot() {
        return new FoodItem(this);
    }

    /** Rolls quantities and status back to an earlier snapshot of the same item. */
    public synchronized void restoreFrom(FoodItem snapshot) {
        if (snapshot.id != id) {
            throw new IllegalArgumentException("Snapshot belongs to another item");
        }
        this.totalQuantity = snapshot.totalQuantity;
        this.availableQuantity = snapshot.availableQuantity;
        this.status = snapshot.status;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        if (this.id != 0 && this.id != id) {
            throw new IllegalStateException("Food id is already assigned");
        }
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public FoodCategory getCategory() {
        return category;
    }

    public String getCafeteria() {
        return cafeteria;
    }

    public int getStaffId() {
        return staffId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public synchronized int getTotalQuantity() {
        return totalQuantity;
    }

    public synchronized FoodStatus getStatus() {
        return status;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FoodItem)) return false;
        return id == ((FoodItem) o).id;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(id);
    }

    @Override
    public String toString() {
        return name + " [" + category + "] " + getAvailableQuantity() + "/" + getTotalQuantity()
                + " @ " + cafeteria;
    }
}
