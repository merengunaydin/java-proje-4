package com.campusfood.model;

import java.io.Serializable;
import java.util.Objects;

/**
 * Abstract base class of every person who uses the system.
 * <p>
 * Common data (id, username, full name) lives here; each concrete subclass decides
 * what it is allowed to do by overriding the abstract permission methods
 * (polymorphism). The password hash is deliberately NOT part of this class, so a
 * User object can be sent over the network without leaking credentials.
 */
public abstract class User implements Serializable {

    private static final long serialVersionUID = 1L;

    private int id;
    private final String username;
    private final String fullName;

    protected User(int id, String username, String fullName) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username must not be empty");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Full name must not be empty");
        }
        this.id = id;
        this.username = username.trim();
        this.fullName = fullName.trim();
    }

    /** @return the role of this user, used for storage and for choosing the dashboard */
    public abstract Role getRole();

    /** @return true if the user may add, edit and remove food items */
    public abstract boolean canManageFood();

    /** @return true if the user may reserve food items */
    public abstract boolean canReserveFood();

    /** @return a short role specific description shown in the UI header */
    public abstract String getDisplayInfo();

    public int getId() {
        return id;
    }

    /** The id is assigned once by the database after the user is inserted. */
    public void setId(int id) {
        if (this.id != 0 && this.id != id) {
            throw new IllegalStateException("User id is already assigned");
        }
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public String getFullName() {
        return fullName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof User)) return false;
        User other = (User) o;
        return id == other.id && username.equals(other.username);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, username);
    }

    @Override
    public String toString() {
        return fullName + " (" + username + ", " + getRole().getDisplayName() + ")";
    }
}
