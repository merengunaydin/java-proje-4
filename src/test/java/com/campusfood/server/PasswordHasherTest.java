package com.campusfood.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void verifiesCorrectPasswordOnly() {
        String stored = PasswordHasher.hash("student123");
        assertTrue(PasswordHasher.verify("student123", stored));
        assertFalse(PasswordHasher.verify("student124", stored));
        assertFalse(stored.contains("student123"));
    }

    @Test
    void samePasswordGivesDifferentHashes() {
        assertNotEquals(PasswordHasher.hash("abcdef"), PasswordHasher.hash("abcdef"));
    }
}
