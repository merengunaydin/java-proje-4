package com.campusfood.model;

/** The kinds of users that can log in to the system. */
public enum Role {
    STUDENT("Student"),
    STAFF("Cafeteria Staff");

    private final String displayName;

    Role(String displayName) {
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
