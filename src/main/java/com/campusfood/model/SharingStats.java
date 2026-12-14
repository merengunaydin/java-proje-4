package com.campusfood.model;

import java.io.Serializable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable summary of how much food has been shared. Computed by the server and
 * pushed to all clients whenever it changes.
 */
public final class SharingStats implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Greenhouse gas emitted per kg of food that is wasted (production, transport,
     * disposal). Approximate value based on FAO food wastage footprint figures.
     */
    public static final double CO2_KG_PER_KG_FOOD = 2.5;

    private final int totalPortionsShared;
    private final int portionsCollected;
    private final int totalReservations;
    private final int availableItems;
    private final int availablePortions;
    private final int totalItemsOffered;
    private final int expiredPortions;
    private final double foodSavedKg;
    private final LinkedHashMap<String, Integer> portionsByCategory;
    private final LinkedHashMap<String, Integer> portionsByCafeteria;

    public SharingStats(int totalPortionsShared, int portionsCollected, int totalReservations,
                        int availableItems, int availablePortions, int totalItemsOffered,
                        int expiredPortions, double foodSavedKg,
                        Map<String, Integer> portionsByCategory,
                        Map<String, Integer> portionsByCafeteria) {
        this.totalPortionsShared = totalPortionsShared;
        this.portionsCollected = portionsCollected;
        this.totalReservations = totalReservations;
        this.availableItems = availableItems;
        this.availablePortions = availablePortions;
        this.totalItemsOffered = totalItemsOffered;
        this.expiredPortions = expiredPortions;
        this.foodSavedKg = foodSavedKg;
        this.portionsByCategory = new LinkedHashMap<>(portionsByCategory);
        this.portionsByCafeteria = new LinkedHashMap<>(portionsByCafeteria);
    }

    /** Portions reserved by students and not cancelled: the "total amount of food shared". */
    public int getTotalPortionsShared() {
        return totalPortionsShared;
    }

    public int getPortionsCollected() {
        return portionsCollected;
    }

    public int getTotalReservations() {
        return totalReservations;
    }

    public int getAvailableItems() {
        return availableItems;
    }

    public int getAvailablePortions() {
        return availablePortions;
    }

    public int getTotalItemsOffered() {
        return totalItemsOffered;
    }

    public int getExpiredPortions() {
        return expiredPortions;
    }

    public double getFoodSavedKg() {
        return foodSavedKg;
    }

    public double getCo2SavedKg() {
        return foodSavedKg * CO2_KG_PER_KG_FOOD;
    }

    public Map<String, Integer> getPortionsByCategory() {
        return Collections.unmodifiableMap(portionsByCategory);
    }

    public Map<String, Integer> getPortionsByCafeteria() {
        return Collections.unmodifiableMap(portionsByCafeteria);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "Shared %d portions in %d reservations (%.1f kg food, %.1f kg CO2e saved)",
                totalPortionsShared, totalReservations, foodSavedKg, getCo2SavedKg());
    }
}
