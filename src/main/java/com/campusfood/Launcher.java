package com.campusfood;

import com.campusfood.client.CampusFoodApp;
import com.campusfood.server.ServerMain;
import com.campusfood.tools.LoadSimulator;

import java.util.Arrays;
import java.util.Locale;

/**
 * Single entry point of the packaged jar.
 * <pre>
 *   java -jar campus-food.jar server [--port 5555]     start the server
 *   java -jar campus-food.jar client [--host=localhost] start a JavaFX client (default)
 *   java -jar campus-food.jar simulate [options]       concurrent reservation test
 * </pre>
 * This class must NOT extend {@code javafx.application.Application}; otherwise a
 * fat jar cannot start JavaFX from the classpath.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "client";
        String[] rest = args.length > 0 ? Arrays.copyOfRange(args, 1, args.length) : args;
        switch (mode) {
            case "server" -> ServerMain.main(rest);
            case "simulate" -> LoadSimulator.main(rest);
            case "client" -> CampusFoodApp.main(rest);
            default -> CampusFoodApp.main(args);
        }
    }
}
