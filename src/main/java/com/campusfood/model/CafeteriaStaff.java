package com.campusfood.model;

/** A cafeteria employee who publishes leftover food and hands it out to students. */
public class CafeteriaStaff extends User {

    private static final long serialVersionUID = 1L;

    private final String cafeteriaName;

    public CafeteriaStaff(int id, String username, String fullName, String cafeteriaName) {
        super(id, username, fullName);
        if (cafeteriaName == null || cafeteriaName.isBlank()) {
            throw new IllegalArgumentException("Cafeteria name must not be empty");
        }
        this.cafeteriaName = cafeteriaName.trim();
    }

    public String getCafeteriaName() {
        return cafeteriaName;
    }

    @Override
    public Role getRole() {
        return Role.STAFF;
    }

    @Override
    public boolean canManageFood() {
        return true;
    }

    @Override
    public boolean canReserveFood() {
        return false;
    }

    @Override
    public String getDisplayInfo() {
        return "Cafeteria: " + cafeteriaName;
    }
}
