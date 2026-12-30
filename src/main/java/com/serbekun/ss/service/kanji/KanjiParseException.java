package com.serbekun.ss.service.kanji;

/**
 * Thrown when fetching or parsing a kanji page fails (network error, timeout,
 * non-2xx HTTP status, unexpected page structure).
 */
public class KanjiParseException extends RuntimeException {

    private final Integer upstreamStatus;

    public KanjiParseException(String message) {
        this(message, null, null);
    }

    public KanjiParseException(String message, Throwable cause) {
        this(message, null, cause);
    }

    public KanjiParseException(String message, int upstreamStatus) {
        this(message, upstreamStatus, null);
    }

    private KanjiParseException(String message, Integer upstreamStatus, Throwable cause) {
        super(message, cause);
        this.upstreamStatus = upstreamStatus;
    }

    /** @return HTTP status returned by the source, or null for a network/parse failure */
    public Integer getUpstreamStatus() {
        return upstreamStatus;
    }
}
