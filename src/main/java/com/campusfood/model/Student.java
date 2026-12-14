package com.campusfood.model;

/** A student who can browse and reserve food that cafeterias share. */
public class Student extends User {

    private static final long serialVersionUID = 1L;

    private final String studentNumber;

    public Student(int id, String username, String fullName, String studentNumber) {
        super(id, username, fullName);
        if (studentNumber == null || !studentNumber.trim().matches("\\d{6,12}")) {
            throw new IllegalArgumentException("Student number must contain 6-12 digits");
        }
        this.studentNumber = studentNumber.trim();
    }

    public String getStudentNumber() {
        return studentNumber;
    }

    @Override
    public Role getRole() {
        return Role.STUDENT;
    }

    @Override
    public boolean canManageFood() {
        return false;
    }

    @Override
    public boolean canReserveFood() {
        return true;
    }

    @Override
    public String getDisplayInfo() {
        return "Student No: " + studentNumber;
    }
}
