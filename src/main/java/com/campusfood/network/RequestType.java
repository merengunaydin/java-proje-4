package com.campusfood.network;

/** All operations a client can ask the server to perform. */
public enum RequestType {
    // no login needed
    PING(false),
    REGISTER(false),
    LOGIN(false),

    // any logged-in user
    LOGOUT(true),
    LIST_AVAILABLE_FOOD(true),
    GET_STATS(true),

    // students
    RESERVE_FOOD(true),
    CANCEL_RESERVATION(true),
    MY_RESERVATIONS(true),

    // cafeteria staff
    ADD_FOOD(true),
    UPDATE_QUANTITY(true),
    REMOVE_FOOD(true),
    MY_FOOD_ITEMS(true),
    CAFETERIA_RESERVATIONS(true),
    MARK_COLLECTED(true);

    private final boolean requiresLogin;

    RequestType(boolean requiresLogin) {
        this.requiresLogin = requiresLogin;
    }

    public boolean requiresLogin() {
        return requiresLogin;
    }
}
