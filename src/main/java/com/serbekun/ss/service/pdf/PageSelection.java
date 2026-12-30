package com.serbekun.ss.service.pdf;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Parses one-based page selections such as {@code 1,3-5}.
 * <p>
 * The parser is deliberately strict about the shape of a range (zero, reversed
 * and out-of-document pages are errors) but keeps the caller's order and
 * repeated pages, because "duplicate this page" and "put page 3 before page 1"
 * are legitimate requests for merging and splitting.
 */
final class PageSelection {

    private PageSelection() {
    }

    /**
     * Resolves a selection to zero-based page indexes, preserving order and duplicates.
     *
     * @param spec the one-based selection
     * @param pageCount number of pages in the document
     * @param field the offending field name for error messages
     * @return zero-based indexes
     */
    static List<Integer> parse(String spec, int pageCount, String field) {
        if (spec == null || spec.isBlank()) {
            throw new IllegalArgumentException(field + " must not be empty");
        }

        List<Integer> selected = new ArrayList<>();
        String[] parts = spec.split(",", -1);
        for (String rawPart : parts) {
            String part = rawPart.strip();
            if (part.isEmpty()) {
                throw new IllegalArgumentException(field + " contains an empty page entry in '" + spec + "'");
            }

            int dash = part.indexOf('-');
            if (dash < 0) {
                selected.add(pageIndex(part, pageCount, field, spec));
                continue;
            }
            if (part.indexOf('-', dash + 1) >= 0) {
                throw new IllegalArgumentException(
                    field + " has an invalid range '" + part + "' — use forms like 1 or 3-5");
            }

            int first = pageNumber(part.substring(0, dash).strip(), pageCount, field, part);
            int last = pageNumber(part.substring(dash + 1).strip(), pageCount, field, part);
            if (last < first) {
                throw new IllegalArgumentException(
                    field + " has a reversed range '" + part + "' — the second page must not be smaller");
            }
            for (int page = first; page <= last; page++) {
                selected.add(page - 1);
            }
        }
        return selected;
    }

    /**
     * Resolves a selection to zero-based page indexes, ignoring repeated pages.
     */
    static Set<Integer> parseUnique(String spec, int pageCount, String field) {
        return new LinkedHashSet<>(parse(spec, pageCount, field));
    }

    /**
     * Returns every zero-based page index in document order.
     */
    static List<Integer> all(int pageCount) {
        List<Integer> pages = new ArrayList<>(pageCount);
        for (int page = 0; page < pageCount; page++) {
            pages.add(page);
        }
        return pages;
    }

    private static int pageIndex(String token, int pageCount, String field, String spec) {
        return pageNumber(token, pageCount, field, spec) - 1;
    }

    private static int pageNumber(String token, int pageCount, String field, String context) {
        if (token.isEmpty()) {
            throw new IllegalArgumentException(
                field + " has a missing page number in '" + context + "' — use forms like 1 or 3-5");
        }

        int page;
        try {
            page = Integer.parseInt(token);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                field + " has an invalid page number '" + token + "' — pages are whole numbers starting at 1");
        }

        if (page < 1 || page > pageCount) {
            throw new IllegalArgumentException(
                field + " refers to page " + page + ", but the document has " + pageCount
                    + (pageCount == 1 ? " page" : " pages") + " (pages are numbered from 1)");
        }
        return page;
    }
}
