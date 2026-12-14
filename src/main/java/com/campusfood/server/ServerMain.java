package com.campusfood.server;

import com.campusfood.CommandLineOptions;
import com.campusfood.network.NetworkConfig;
import com.campusfood.server.db.DatabaseManager;

import java.io.IOException;
import java.net.BindException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import java.util.Locale;

/**
 * Starts the server.
 * <pre>
 *   java -jar campus-food.jar server [--port 5555] [--db campusfood.db] [--staff-code STAFF-2026]
 * </pre>
 * Type {@code status} to see connected clients and {@code quit} to stop.
 */
public final class ServerMain {

    static {
        // one line per log record: "13:44:02 INFO    Server listening on port 5555"
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tT %4$-7s %5$s%6$s%n");
        // keeps the log alive until "Server stopped" is written on Ctrl+C (see ServerLogManager)
        if (System.getProperty("java.util.logging.manager") == null) {
            System.setProperty("java.util.logging.manager", ServerLogManager.class.getName());
        }
    }

    private static final Logger LOG = Logger.getLogger(ServerMain.class.getName());

    public static final String DEFAULT_STAFF_CODE = "STAFF-2026";

    private static final String USAGE =
            "Usage: java -jar campus-food.jar server [--port 5555] [--db campusfood.db] [--staff-code STAFF-2026]";

    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        int port;
        String dbPath;
        String staffCode;
        try {
            CommandLineOptions options = CommandLineOptions.parse(args, "port", "db", "staff-code");
            port = options.getInt("port", NetworkConfig.DEFAULT_PORT, 1, 65535);
            dbPath = options.get("db", "campusfood.db");
            staffCode = options.get("staff-code", DEFAULT_STAFF_CODE);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }

        DatabaseManager db;
        try {
            db = new DatabaseManager(dbPath);
        } catch (SQLException e) {
            System.err.println("Error: cannot open the database '" + dbPath + "': " + e.getMessage());
            System.exit(1);
            return;
        }
        FoodService service = new FoodService(db, staffCode);
        FoodServer server = new FoodServer(port, service, Duration.ofSeconds(15));
        // take the port first: if it is in use, stop before the demo data is written
        try {
            server.bind();
        } catch (BindException e) {
            closeQuietly(db);
            System.err.println("Error: port " + port + " is already in use (is another server running?). "
                    + "Choose another port with --port.");
            System.exit(1);
            return;
        } catch (IOException e) {
            closeQuietly(db);
            System.err.println("Error: cannot open port " + port + ": " + e.getMessage());
            System.exit(1);
            return;
        }
        DemoDataSeeder.seedIfEmpty(db, service, staffCode);
        server.start();
        LOG.info("Database: " + dbPath + " | staff registration code: " + staffCode);
        LOG.info(service.getStatistics().toString());

        AtomicBoolean stopped = new AtomicBoolean();
        Runnable shutdown = () -> {
            if (stopped.compareAndSet(false, true)) {
                server.stop();
                closeQuietly(db);
                ServerLogManager.releaseReset();
            }
        };
        ServerLogManager.holdResetUntilShutdown();
        // Ctrl+C / kill ("quit" calls shutdown itself before exiting)
        Runtime.getRuntime().addShutdownHook(new Thread(shutdown, "shutdown-hook"));

        System.out.println("Commands: status | stats | quit");
        Scanner console = new Scanner(System.in);
        while (server.isRunning() && console.hasNextLine()) {
            String cmd = console.nextLine().trim().toLowerCase(Locale.ROOT);
            switch (cmd) {
                case "status" -> System.out.println(server.getConnectedClientCount() + " client(s) connected");
                case "stats" -> System.out.println(service.getStatistics());
                case "quit", "exit", "stop" -> {
                    shutdown.run();
                    System.exit(0);
                }
                case "" -> { }
                default -> System.out.println("Unknown command. Use: status | stats | quit");
            }
        }
        // stdin closed (e.g. started in background): keep serving until killed
        Thread.currentThread().join();
    }

    private static void closeQuietly(DatabaseManager db) {
        try {
            db.close();
        } catch (Exception ignored) {
            // shutting down anyway
        }
    }
}
