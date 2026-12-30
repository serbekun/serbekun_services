package com.serbekun.ss.domain.dto.http.pdf;

import java.util.List;

/**
 * JSON view of a PDF's pages, optionally with PNG previews for a leading
 * prefix of the document.
 *
 * @param pageCount total number of pages
 * @param pages every page in document order
 */
public record V0PdfInfoResponse(int pageCount, List<Page> pages) {

    /**
     * One page's metadata and preview.
     *
     * @param number one-based page number
     * @param rotation current rotation normalised to 0, 90, 180 or 270
     * @param thumbnail PNG as a {@code data:} URL, or {@code null} when not rendered
     */
    public record Page(int number, int rotation, String thumbnail) {
    }
}
