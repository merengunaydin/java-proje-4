package com.campusfood.model;

import com.campusfood.exception.FoodExpiredException;
import com.campusfood.exception.InsufficientQuantityException;
import com.campusfood.exception.ReservationException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodItemTest {

    private static FoodItem item(int qty, LocalDateTime expires) {
        FoodItem f = new FoodItem("Soup", "", FoodCategory.SOUP, qty, "Main", 1,
                LocalDateTime.now().minusHours(1), expires);
        f.setId(1);
        return f;
    }

    @Test
    void reserveReducesQuantity() throws ReservationException {
        FoodItem f = item(10, LocalDateTime.now().plusHours(2));
        f.reserve(3);
        assertEquals(7, f.getAvailableQuantity());
        assertEquals(3, f.getReservedQuantity());
        assertEquals(FoodStatus.AVAILABLE, f.getStatus());
    }

    @Test
    void lastPortionMarksSoldOut() throws ReservationException {
        FoodItem f = item(2, LocalDateTime.now().plusHours(2));
        f.reserve(2);
        assertEquals(0, f.getAvailableQuantity());
        assertEquals(FoodStatus.SOLD_OUT, f.getStatus());
        assertFalse(f.isReservable());
    }

    @Test
    void cannotReserveMoreThanAvailable() {
        FoodItem f = item(2, LocalDateTime.now().plusHours(2));
        InsufficientQuantityException e = assertThrows(InsufficientQuantityException.class, () -> f.reserve(3));
        assertEquals(2, e.getAvailable());
        assertEquals(2, f.getAvailableQuantity(), "a failed reservation must not change the quantity");
    }

    @Test
    void cannotReserveZeroOrNegative() {
        FoodItem f = item(5, LocalDateTime.now().plusHours(2));
        assertThrows(ReservationException.class, () -> f.reserve(0));
        assertThrows(ReservationException.class, () -> f.reserve(-1));
    }

    @Test
    void cannotReserveExpiredFood() {
        FoodItem f = item(5, LocalDateTime.now().minusMinutes(1));
        assertThrows(FoodExpiredException.class, () -> f.reserve(1));
        assertEquals(FoodStatus.EXPIRED, f.getStatus());
    }

    @Test
    void releaseGivesPortionsBack() throws ReservationException {
        FoodItem f = item(2, LocalDateTime.now().plusHours(2));
        f.reserve(2);
        f.release(1);
        assertEquals(1, f.getAvailableQuantity());
        assertEquals(FoodStatus.AVAILABLE, f.getStatus());
    }

    @Test
    void removedItemCannotBeReserved() {
        FoodItem f = item(5, LocalDateTime.now().plusHours(2));
        f.markRemoved();
        assertThrows(ReservationException.class, () -> f.reserve(1));
    }

    @Test
    void updateQuantityAdjustsTotal() throws ReservationException {
        FoodItem f = item(10, LocalDateTime.now().plusHours(2));
        f.reserve(4);                    // 6 left, 4 reserved
        f.updateAvailableQuantity(16);   // staff adds 10 more
        assertEquals(16, f.getAvailableQuantity());
        assertEquals(20, f.getTotalQuantity());
        assertEquals(4, f.getReservedQuantity());
    }

    @Test
    void snapshotIsIndependent() throws ReservationException {
        FoodItem f = item(5, LocalDateTime.now().plusHours(2));
        FoodItem copy = f.snapshot();
        f.reserve(5);
        assertEquals(5, copy.getAvailableQuantity());
        assertTrue(copy.isReservable());
    }

    @Test
    void polymorphicUserPermissions() {
        User s = new Student(1, "ali", "Ali Kaya", "22010001");
        User c = new CafeteriaStaff(2, "ayse", "Ayse Yilmaz", "Main");
        assertTrue(s.canReserveFood());
        assertFalse(s.canManageFood());
        assertTrue(c.canManageFood());
        assertFalse(c.canReserveFood());
        assertEquals(Role.STUDENT, s.getRole());
        assertEquals(Role.STAFF, c.getRole());
    }

    @Test
    void invalidStudentNumberRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Student(1, "ali", "Ali", "12ab"));
    }
}
