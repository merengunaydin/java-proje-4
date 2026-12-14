package com.campusfood.server;

import com.campusfood.network.ServerEvent;

/**
 * Observer that is told about every change in the food service. The network server
 * registers one to broadcast events to all clients; tests can register their own.
 */
@FunctionalInterface
public interface FoodEventListener {
    void onEvent(ServerEvent event);
}
