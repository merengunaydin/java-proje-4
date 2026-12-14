package com.campusfood;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandLineOptionsTest {

    @Test
    void bothSpellingsAreAccepted() {
        CommandLineOptions a = CommandLineOptions.parse(new String[]{"--port", "5600", "--db", "x.db"}, "port", "db");
        CommandLineOptions b = CommandLineOptions.parse(new String[]{"--port=5600", "--db=x.db"}, "port", "db");
        for (CommandLineOptions o : new CommandLineOptions[]{a, b}) {
            assertEquals(5600, o.getInt("port", 5555, 1, 65535));
            assertEquals("x.db", o.get("db", "campusfood.db"));
        }
    }

    @Test
    void defaultsWhenAbsent() {
        CommandLineOptions o = CommandLineOptions.parse(new String[0], "port", "db");
        assertEquals(5555, o.getInt("port", 5555, 1, 65535));
        assertEquals("campusfood.db", o.get("db", "campusfood.db"));
    }

    @Test
    void mistakesAreReportedInsteadOfIgnored() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> CommandLineOptions.parse(new String[]{"--prot", "5600"}, "port")).getMessage().startsWith("Unknown option --prot"));
        assertEquals("Missing value for --port", assertThrows(IllegalArgumentException.class,
                () -> CommandLineOptions.parse(new String[]{"--port"}, "port")).getMessage());
        assertEquals("Missing value for --port", assertThrows(IllegalArgumentException.class,
                () -> CommandLineOptions.parse(new String[]{"--port", "--db", "x"}, "port", "db")).getMessage());
        assertEquals("Unexpected argument '5600'", assertThrows(IllegalArgumentException.class,
                () -> CommandLineOptions.parse(new String[]{"5600"}, "port")).getMessage());
        CommandLineOptions bad = CommandLineOptions.parse(new String[]{"--port=abc"}, "port");
        assertThrows(IllegalArgumentException.class, () -> bad.getInt("port", 5555, 1, 65535));
        CommandLineOptions range = CommandLineOptions.parse(new String[]{"--port", "70000"}, "port");
        assertThrows(IllegalArgumentException.class, () -> range.getInt("port", 5555, 1, 65535));
    }
}
