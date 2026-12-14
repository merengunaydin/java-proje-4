package com.campusfood.server;

import java.util.logging.LogManager;

/**
 * Keeps the console log working while the server shuts down.
 * <p>
 * On Ctrl+C or {@code kill} the JDK runs its own shutdown hook, which removes all log
 * handlers ({@link LogManager#reset()}). It runs at the same time as the server's
 * shutdown hook, so the last log lines, such as "Server stopped", were often lost.
 * While the server is running, this manager postpones that reset until
 * {@link #releaseReset()} is called at the end of the server's shutdown.
 * <p>
 * {@link ServerMain} selects it with the system property
 * {@code java.util.logging.manager}, before the first logger is created.
 */
public final class ServerLogManager extends LogManager {

    private static volatile boolean holdReset;
    private static volatile boolean resetRequested;

    /** Created by the JDK through the {@code java.util.logging.manager} property. */
    public ServerLogManager() {
    }

    @Override
    public void reset() {
        if (holdReset) {
            resetRequested = true; // done in releaseReset()
            return;
        }
        super.reset();
    }

    /** Called once the server is running: a reset now waits for {@link #releaseReset()}. */
    static void holdResetUntilShutdown() {
        holdReset = true;
    }

    /** Called when the server has stopped and written its last log line. */
    static void releaseReset() {
        holdReset = false;
        if (resetRequested) {
            LogManager.getLogManager().reset();
        }
    }
}
