package com.serbekun.ss.service.kanji;

import java.util.Objects;

import com.serbekun.ss.domain.models.kanji.KanjiData;

/**
 * Business entry point for looking up a kanji. Validates the input before it
 * reaches the external source and turns an unparsable page into a fetch error.
 */
public class KanjiService {

    private static final int MAX_KANJI_LENGTH = 5;

    private final KanjiPageParser parser;

    public KanjiService(KanjiPageParser parser) {
        this.parser = Objects.requireNonNull(parser, "parser");
    }

    /**
     * Fetches and parses the page for one to five kanji characters.
     *
     * @param input kanji to look up; surrounding whitespace is ignored
     * @return parsed kanji data
     * @throws IllegalArgumentException if the input is missing, longer than five
     *                                  characters or contains a non-kanji character
     * @throws KanjiParseException      if the page cannot be fetched or parsed
     */
    public KanjiData lookup(String input) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("kanji parameter is required");
        }
        String value = input.strip();
        int[] codePoints = value.codePoints().toArray();
        if (codePoints.length > MAX_KANJI_LENGTH) {
            throw new IllegalArgumentException("Expected 1-5 kanji characters");
        }
        for (int codePoint : codePoints) {
            if (Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.HAN) {
                throw new IllegalArgumentException("Expected 1-5 kanji characters");
            }
        }

        KanjiData data = parser.fetch(value);
        if (data.kanji() == null || data.kanji().isBlank()) {
            throw new KanjiParseException("Kanji page did not contain a kanji");
        }
        return data;
    }
}
