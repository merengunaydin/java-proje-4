package com.campusfood.server;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Background task that runs on its own scheduled thread, independent of client
 * requests. At a fixed rate it marks food whose expiration time has passed as
 * expired (so it disappears from students' lists) and sends "expires soon" warnings.
 */
public class ExpirationMonitor {

    private static final Logger LOG = Logger.getLogger(ExpirationMonitor.class.getName());

    private final FoodService service;
    private final Duration interval;
    private ScheduledExecutorService scheduler;

    public ExpirationMonitor(FoodService service, Duration interval) {
        this.service = service;
        this.interval = interval;
    }

    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "expiration-monitor");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(this::runCheck, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
        LOG.info("Expiration monitor started (every " + interval.toSeconds() + " s)");
    }

    private void runCheck() {
        try {
            int expired = service.checkExpirations(LocalDateTime.now());
            if (expired > 0) {
                LOG.info(expired + " food item(s) expired");
            }
        } catch (RuntimeException e) {
            // an exception escaping here would silently cancel all future runs
            LOG.log(Level.WARNING, "Expiration check failed", e);
        }
    }

    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }
}
