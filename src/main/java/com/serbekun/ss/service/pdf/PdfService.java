package com.serbekun.ss.service.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Page-level PDF operations — inspect, rotate, merge and split.
 * <p>
 * Nothing is stored: every operation reads the supplied bytes and returns new
 * bytes. Page selections are one-based and may repeat; merge and split keep the
 * caller's order, so duplicating a page is simply listing it twice.
 * <p>
 * Merge and split build a new document by importing pages, which preserves the
 * pages themselves (content, appearance and rotation) but not document-level
 * structures such as outlines, attachments or AcroForm fields. Rotation edits
 * the original document pages, so everything else in that file stays in place.
 * Password-protected PDFs are refused rather than modified without permission.
 */
public class PdfService {

    private static final Logger log = LoggerFactory.getLogger(PdfService.class);

    /** Bound on pages read or produced by one request. */
    public static final int MAX_PAGES = 10_000;

    /** Bound on files combined by one merge request. */
    public static final int MAX_MERGE_FILES = 50;

    /** Bound on preview thumbnails rendered by one inspect request. */
    public static final int MAX_PREVIEW_PAGES = 50;

    private static final int THUMBNAIL_WIDTH = 160;
    private static final int THUMBNAIL_MAX_HEIGHT = 240;
    private static final float MIN_RENDER_SCALE = 0.01f;

    /**
     * One page as reported by {@link #inspect}.
     *
     * @param number one-based page number
     * @param rotation current rotation normalised to 0, 90, 180 or 270
     * @param thumbnailPng PNG preview bytes, or {@code null} when not rendered
     */
    public record PageInfo(int number, int rotation, byte[] thumbnailPng) {
    }

    /**
     * Document metadata and page previews.
     *
     * @param pageCount total number of pages
     * @param pages every page in document order
     */
    public record DocumentInfo(int pageCount, List<PageInfo> pages) {
        public DocumentInfo {
            pages = List.copyOf(pages);
        }
    }

    /**
     * One PDF produced by splitting.
     *
     * @param index one-based part number
     * @param bytes the PDF bytes
     */
    public record PdfPart(int index, byte[] bytes) {
    }

    /**
     * Reports page count, current rotations and optionally renders the first
     * pages as PNG thumbnails.
     *
     * @param pdf the PDF bytes
     * @param previewPages how many leading pages to render, 0…{@value #MAX_PREVIEW_PAGES}
     * @return document info
     * @throws IllegalArgumentException for an unreadable, encrypted or oversized document
     */
    public DocumentInfo inspect(byte[] pdf, int previewPages) {
        if (previewPages < 0 || previewPages > MAX_PREVIEW_PAGES) {
            throw new IllegalArgumentException(
                "preview must be between 0 and " + MAX_PREVIEW_PAGES);
        }

        try (PDDocument document = load(pdf, "file")) {
            int pageCount = document.getNumberOfPages();
            PDFRenderer renderer = previewPages > 0 ? new PDFRenderer(document) : null;
            List<PageInfo> pages = new ArrayList<>(pageCount);
            for (int index = 0; index < pageCount; index++) {
                PDPage page = document.getPage(index);
                byte[] thumbnail = index < previewPages
                    ? renderThumbnail(renderer, page, index)
                    : null;
                pages.add(new PageInfo(index + 1, normalizedRotation(page), thumbnail));
            }
            return new DocumentInfo(pageCount, pages);
        } catch (IOException e) {
            // Closing a read-only in-memory document should not fail; if it does,
            // the caller still gets a usable answer only when reading succeeded.
            throw new IllegalStateException("Could not close PDF document", e);
        }
    }

    /**
     * Rotates selected pages and returns the modified document. Unselected
     * pages, page order and document-level structures stay untouched.
     *
     * @param pdf the PDF bytes
     * @param pagesSpec optional one-based selection; null or blank means every page
     * @param degreesSpec a rotation that normalises to 90, 180 or 270
     * @return the rotated PDF bytes
     * @throws IllegalArgumentException for bad input, pages, angle or PDF
     */
    public byte[] rotate(byte[] pdf, String pagesSpec, String degreesSpec) {
        int degrees = parseDegrees(degreesSpec);

        try (PDDocument document = load(pdf, "file")) {
            int pageCount = document.getNumberOfPages();
            Set<Integer> selected = pagesSpec == null || pagesSpec.isBlank()
                ? new LinkedHashSet<>(PageSelection.all(pageCount))
                : PageSelection.parseUnique(pagesSpec, pageCount, "pages");

            for (int index : selected) {
                PDPage page = document.getPage(index);
                page.setRotation(Math.floorMod(normalizedRotation(page) + degrees, 360));
            }
            return save(document);
        } catch (IOException e) {
            throw new IllegalStateException("Could not close PDF document", e);
        }
    }

    /**
     * Joins pages from one or more PDFs in order into a new document.
     *
     * @param files PDF bytes in output order
     * @param pageRanges optional selection per file; null entry or blank means all pages
     * @return the merged PDF bytes
     * @throws IllegalArgumentException for bad files, selections or PDFs
     */
    public byte[] merge(List<byte[]> files, List<String> pageRanges) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("at least one PDF is required");
        }
        if (files.size() > MAX_MERGE_FILES) {
            throw new IllegalArgumentException("at most " + MAX_MERGE_FILES + " PDFs can be merged at once");
        }
        if (pageRanges != null && pageRanges.size() != files.size()) {
            throw new IllegalArgumentException(
                "pageRanges must have one entry per file (" + files.size() + ")");
        }

        List<PDDocument> sources = new ArrayList<>(files.size());
        try {
            for (int index = 0; index < files.size(); index++) {
                sources.add(load(files.get(index), fileLabel(index)));
            }

            List<List<Integer>> selections = new ArrayList<>(files.size());
            int totalPages = 0;
            for (int index = 0; index < sources.size(); index++) {
                String spec = pageRanges == null ? null : pageRanges.get(index);
                int pageCount = sources.get(index).getNumberOfPages();
                List<Integer> selected = spec == null || spec.isBlank()
                    ? PageSelection.all(pageCount)
                    : PageSelection.parse(spec, pageCount,
                        "pageRanges[" + index + "] (" + fileLabel(index) + ")");
                totalPages += selected.size();
                if (totalPages > MAX_PAGES) {
                    throw new IllegalArgumentException(
                        "the merged document would have more than " + MAX_PAGES + " pages");
                }
                selections.add(selected);
            }

            try (PDDocument target = new PDDocument()) {
                for (int index = 0; index < sources.size(); index++) {
                    PDDocument source = sources.get(index);
                    for (int pageIndex : selections.get(index)) {
                        try {
                            target.importPage(source.getPage(pageIndex));
                        } catch (IOException e) {
                            throw new IllegalArgumentException(
                                fileLabel(index) + " has an unreadable page " + (pageIndex + 1), e);
                        }
                    }
                }
                return save(target);
            } catch (IOException e) {
                throw new IllegalStateException("Could not close PDF document", e);
            }
        } finally {
            closeAll(sources);
        }
    }

    /**
     * Splits a PDF into separate documents, one per requested group of pages.
     *
     * @param pdf the PDF bytes
     * @param groupSpecs one-based selections, one per output PDF; null means one page per PDF
     * @return parts in the order of the groups
     * @throws IllegalArgumentException for bad input, selections or PDF
     */
    public List<PdfPart> split(byte[] pdf, List<String> groupSpecs) {
        try (PDDocument source = load(pdf, "file")) {
            int pageCount = source.getNumberOfPages();
            List<List<Integer>> groups = new ArrayList<>();

            if (groupSpecs == null) {
                for (int page = 0; page < pageCount; page++) {
                    groups.add(List.of(page));
                }
            } else {
                if (groupSpecs.isEmpty()) {
                    throw new IllegalArgumentException("groups must contain at least one page range");
                }
                for (int index = 0; index < groupSpecs.size(); index++) {
                    groups.add(PageSelection.parse(
                        groupSpecs.get(index), pageCount, "groups[" + index + "]"));
                }
            }

            int totalPages = 0;
            for (List<Integer> group : groups) {
                totalPages += group.size();
                if (totalPages > MAX_PAGES) {
                    throw new IllegalArgumentException(
                        "the split result would contain more than " + MAX_PAGES + " pages");
                }
            }

            List<PdfPart> parts = new ArrayList<>(groups.size());
            for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
                List<Integer> group = groups.get(groupIndex);
                try (PDDocument target = new PDDocument()) {
                    for (int pageIndex : group) {
                        try {
                            target.importPage(source.getPage(pageIndex));
                        } catch (IOException e) {
                            throw new IllegalArgumentException(
                                "file has an unreadable page " + (pageIndex + 1), e);
                        }
                    }
                    parts.add(new PdfPart(groupIndex + 1, save(target)));
                }
            }
            return parts;
        } catch (IOException e) {
            throw new IllegalStateException("Could not close PDF document", e);
        }
    }

    // region internals

    /**
     * Opens a PDF and applies the checks every operation shares. The caller owns
     * the returned document and must close it.
     */
    private static PDDocument load(byte[] bytes, String label) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException(label + " is empty — a PDF file is required");
        }

        PDDocument document;
        try {
            document = Loader.loadPDF(bytes);
        } catch (InvalidPasswordException e) {
            throw new IllegalArgumentException(
                label + " is password-protected; password-protected PDFs are not supported", e);
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException(label + " is not a readable PDF", e);
        }

        try {
            if (document.isEncrypted()) {
                throw new IllegalArgumentException(
                    label + " is encrypted; encrypted PDFs are not supported");
            }
            int pageCount = document.getNumberOfPages();
            if (pageCount == 0) {
                throw new IllegalArgumentException(label + " has no pages");
            }
            if (pageCount > MAX_PAGES) {
                throw new IllegalArgumentException(
                    label + " has " + pageCount + " pages; the limit is " + MAX_PAGES);
            }
            return document;
        } catch (RuntimeException e) {
            closeQuietly(document);
            throw e;
        }
    }

    private static int parseDegrees(String degreesSpec) {
        if (degreesSpec == null || degreesSpec.isBlank()) {
            throw new IllegalArgumentException("degrees is required — use 90, 180 or 270");
        }

        int degrees;
        try {
            degrees = Integer.parseInt(degreesSpec.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "degrees must be 90, 180 or 270 (negative equivalents are accepted)");
        }
        int normalized = Math.floorMod(degrees, 360);
        if (normalized != 90 && normalized != 180 && normalized != 270) {
            throw new IllegalArgumentException(
                "degrees must be 90, 180 or 270 (negative equivalents are accepted)");
        }
        return normalized;
    }

    private static int normalizedRotation(PDPage page) {
        int rounded = Math.round(page.getRotation() / 90.0f) * 90;
        return Math.floorMod(rounded, 360);
    }

    private static byte[] renderThumbnail(PDFRenderer renderer, PDPage page, int pageIndex) {
        try {
            PDRectangle box = page.getCropBox();
            int rotation = normalizedRotation(page);
            boolean quarterTurn = rotation == 90 || rotation == 270;
            float width = quarterTurn ? box.getHeight() : box.getWidth();
            float height = quarterTurn ? box.getWidth() : box.getHeight();
            if (width <= 0 || height <= 0) {
                return null;
            }

            float scale = Math.min(
                THUMBNAIL_WIDTH / width,
                (float) THUMBNAIL_MAX_HEIGHT / height);
            BufferedImage image = renderer.renderImage(
                pageIndex, Math.max(scale, MIN_RENDER_SCALE), ImageType.RGB);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", png)) {
                return null;
            }
            return png.toByteArray();
        } catch (Exception e) {
            // A preview is a convenience: one unrenderable page must not make the
            // whole document unreadable in the UI.
            log.debug("Could not render preview for PDF page {}: {}", pageIndex + 1, e.getMessage());
            return null;
        }
    }

    private static byte[] save(PDDocument document) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.save(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write PDF document", e);
        }
    }

    private static String fileLabel(int zeroBasedIndex) {
        return "file " + (zeroBasedIndex + 1);
    }

    private static void closeAll(List<PDDocument> documents) {
        for (PDDocument document : documents) {
            closeQuietly(document);
        }
    }

    private static void closeQuietly(PDDocument document) {
        try {
            document.close();
        } catch (IOException e) {
            log.debug("Could not close PDF document: {}", e.getMessage());
        }
    }

    // endregion
}
