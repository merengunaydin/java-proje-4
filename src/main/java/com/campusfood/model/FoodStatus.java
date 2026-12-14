package com.campusfood.model;

/** Life cycle of a shared food item. */
public enum FoodStatus {
    AVAILABLE("Available"),
    SOLD_OUT("All Reserved"),
    EXPIRED("Expired"),
    REMOVED("Removed");

    private final String displayName;

    FoodStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
