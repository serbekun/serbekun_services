package com.serbekun.ss.service.burnimage;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Background service that periodically removes burn images whose deadline has
 * passed, mirroring {@link com.serbekun.ss.service.burnlink.BurnLinkCleanupService}.
 */
public class BurnImageCleanupService {

    private static final Logger log = LoggerFactory.getLogger(BurnImageCleanupService.class);

    private final BurnImageService service;
    private final long intervalSeconds;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public BurnImageCleanupService(BurnImageService service, long intervalSeconds) {
        this.service = service;
        this.intervalSeconds = intervalSeconds;
    }

    /** Start the periodic cleanup task. */
    public void start() {
        log.info("Starting burn-image cleanup service (interval={}s)", intervalSeconds);
        scheduler.scheduleAtFixedRate(
                this::cleanup,
                intervalSeconds,
                intervalSeconds,
                TimeUnit.SECONDS);
    }

    /** Stop the cleanup scheduler. */
    public void stop() {
        log.info("Stopping burn-image cleanup service");
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void cleanup() {
        try {
            service.deleteExpired();
        } catch (Exception e) {
            log.error("Error during burn-image cleanup cycle", e);
        }
    }
}
