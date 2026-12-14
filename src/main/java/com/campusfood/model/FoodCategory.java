package com.campusfood.model;

/**
 * Food categories. Each category carries an average portion weight that is used to
 * estimate how much food waste (in kg) the system has prevented.
 */
public enum FoodCategory {
    MAIN_DISH("Main Dish", 0.35),
    SOUP("Soup", 0.30),
    SALAD("Salad", 0.20),
    SANDWICH("Sandwich", 0.20),
    BAKERY("Bakery", 0.12),
    DESSERT("Dessert", 0.15),
    FRUIT("Fruit", 0.18),
    BEVERAGE("Beverage", 0.25),
    OTHER("Other", 0.25);

    private final String displayName;
    private final double averagePortionKg;

    FoodCategory(String displayName, double averagePortionKg) {
        this.displayName = displayName;
        this.averagePortionKg = averagePortionKg;
    }

    public String getDisplayName() {
        return displayName;
    }

    public double getAveragePortionKg() {
        return averagePortionKg;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
