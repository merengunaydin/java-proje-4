package com.campusfood.client.view;

/** A screen part that can reload its data from the server. */
public interface Refreshable {

    /** Reloads data from the server (asynchronously). */
    void refresh();

    /** Called every 30 seconds so that "time left" values stay correct. */
    default void tick() {
    }
}
