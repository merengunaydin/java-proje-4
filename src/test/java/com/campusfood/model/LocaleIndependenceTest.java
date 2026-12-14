package com.campusfood.model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The team's computers use a Turkish locale; text handling must not depend on it. */
class LocaleIndependenceTest {

    private Locale saved;

    @BeforeEach
    void turkish() {
        saved = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
    }

    @AfterEach
    void restore() {
        Locale.setDefault(saved);
    }

    private static FoodItem item(String name, String cafeteria, String description) {
        return new FoodItem(name, description, FoodCategory.OTHER, 1, cafeteria, 1,
                LocalDateTime.now(), LocalDateTime.now().plusHours(1));
    }

    @Test
    void searchIgnoresCaseWithTurkishLocale() {
        FoodItem simit = item("Simit", "Main Cafeteria", "Baked this morning");
        for (String q : new String[]{"simit", "SIMIT", "Simit", "sımıt", " SİMİT ", "CAFETERIA", "baked", "MORNING", ""}) {
            assertTrue(simit.matchesSearch(q), q);
        }
        assertTrue(simit.matchesSearch(null));
        assertFalse(simit.matchesSearch("soup"));
        assertTrue(item("Izgara Köfte", "Engineering Cafeteria", "").matchesSearch("ızgara"));
        assertTrue(item("İskender", "Engineering Cafeteria", "").matchesSearch("iskender"));
    }

    @Test
    void statisticsTextUsesADecimalPoint() {
        SharingStats s = new SharingStats(9, 3, 3, 6, 103, 6, 0, 1.86, Map.of(), Map.of());
        assertEquals("Shared 9 portions in 3 reservations (1.9 kg food, 4.7 kg CO2e saved)", s.toString());
    }
}
