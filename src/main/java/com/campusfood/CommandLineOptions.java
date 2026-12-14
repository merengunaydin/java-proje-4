package com.campusfood;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Command line options shared by the server, the client and the load simulator.
 * Both {@code --port 5600} and {@code --port=5600} are accepted. An unknown option or a
 * missing value is an error: silently ignoring a typo could start the server on the
 * default port with the default (demo) database.
 */
public final class CommandLineOptions {

    private final Map<String, String> values = new HashMap<>();

    private CommandLineOptions() {
    }

    /**
     * @param args    the arguments as given on the command line
     * @param allowed option names without the leading "--", e.g. "port", "db"
     * @throws IllegalArgumentException with a message for the user
     */
    public static CommandLineOptions parse(String[] args, String... allowed) {
        List<String> known = Arrays.asList(allowed);
        CommandLineOptions options = new CommandLineOptions();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--") || arg.length() == 2) {
                throw new IllegalArgumentException("Unexpected argument '" + arg + "'");
            }
            String name;
            String value;
            int eq = arg.indexOf('=');
            if (eq > 0) {
                name = arg.substring(2, eq);
                value = arg.substring(eq + 1);
            } else {
                name = arg.substring(2);
                if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                    throw new IllegalArgumentException("Missing value for --" + name);
                }
                value = args[++i];
            }
            if (!known.contains(name)) {
                throw new IllegalArgumentException("Unknown option --" + name
                        + " (allowed: --" + String.join(", --", known) + ")");
            }
            options.values.put(name, value);
        }
        return options;
    }

    public String get(String name, String defaultValue) {
        String v = values.get(name);
        return v == null || v.isBlank() ? defaultValue : v.trim();
    }

    /** @throws IllegalArgumentException if the value is not a whole number in [min, max] */
    public int getInt(String name, int defaultValue, int min, int max) {
        String v = values.get(name);
        if (v == null) {
            return defaultValue;
        }
        try {
            int n = Integer.parseInt(v.trim());
            if (n >= min && n <= max) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // reported below
        }
        throw new IllegalArgumentException("--" + name + " must be a whole number between " + min + " and " + max
                + " (got '" + v + "')");
    }
}
