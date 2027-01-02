package com.serbekun.ss.service.burnimage;

/**
 * Thrown when an uploaded burn-image payload exceeds the configured size limit.
 */
public class BurnImageTooLargeException extends RuntimeException {

    public BurnImageTooLargeException(String message) {
        super(message);
    }
}
