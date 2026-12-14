package com.campusfood.network;

/** Kinds of events the server pushes to every connected client without being asked. */
public enum EventType {
    /** A cafeteria published a new food item. data = FoodItem */
    FOOD_ADDED,
    /** Quantity or status of an item changed. data = FoodItem */
    FOOD_UPDATED,
    /** Reservations changed (new, cancelled, collected). data = null */
    RESERVATIONS_CHANGED,
    /** New sharing statistics. data = SharingStats */
    STATS_UPDATED,
    /** A text notification, e.g. "Soup expires in 20 minutes". data = null */
    NOTIFICATION
}
