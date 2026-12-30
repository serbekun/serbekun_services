package com.serbekun.ss.http.handles.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.http.UploadedFile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.serbekun.ss.domain.dto.http.ErrorResponse;
import com.serbekun.ss.domain.dto.http.pdf.V0PdfInfoResponse;
import com.serbekun.ss.service.pdf.PdfService;

/**
 * HTTP handler for PDF tools: inspect, rotate, merge and split.
 * <p>
 * Input is multipart and output is either JSON (only {@code /info}) or a file
 * download. Nothing is stored; every response is marked {@code no-store}
 * because the documents belong to the caller. Output names are fixed ASCII
 * strings — an uploaded filename is used only, after sanitising, inside a ZIP
 * archive, never in a response header.
 */
public class ApiV0PdfHttp {

    private static final Logger log = LoggerFactory.getLogger(ApiV0PdfHttp.class);

    private static final String FILE_FIELD = "file";
    private static final String FILES_FIELD = "files";
    private static final String MERGED_FILENAME = "merged.pdf";
    private static final String ROTATED_FILENAME = "rotated.pdf";
    private static final String SPLIT_FILENAME = "split.zip";
    private static final int MAX_STEM_LENGTH = 80;

    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final PdfService pdfService;

    public ApiV0PdfHttp(PdfService pdfService) {
        this.pdfService = pdfService;
    }

    /** Main handler for the API endpoints. */
    public void main(Context ctx) {
        String path = ctx.path();
        switch (ctx.method()) {
            case POST -> {
                try {
                    if (path.endsWith("/info")) {
                        handleInfo(ctx);
                    } else if (path.endsWith("/rotate")) {
                        handleRotate(ctx);
                    } else if (path.endsWith("/merge")) {
                        handleMerge(ctx);
                    } else if (path.endsWith("/split")) {
                        handleSplit(ctx);
                    } else {
                        ctx.status(HttpStatus.NOT_FOUND);
                    }
                } catch (IllegalArgumentException e) {
                    badRequest(ctx, e.getMessage());
                } catch (IOException e) {
                    log.error("Failed to read a PDF upload", e);
                    serverError(ctx, "Failed to read the uploaded PDF");
                } catch (Exception e) {
                    log.error("PDF operation failed", e);
                    serverError(ctx, "PDF operation failed");
                }
            }
            default -> ctx.status(HttpStatus.METHOD_NOT_ALLOWED);
        }
    }

    // region info

    private void handleInfo(Context ctx) throws IOException {
        byte[] pdf = singleFile(ctx);
        int preview = parsePreview(ctx.queryParam("preview"));
        PdfService.DocumentInfo info = pdfService.inspect(pdf, preview);

        List<V0PdfInfoResponse.Page> pages = new ArrayList<>(info.pages().size());
        for (PdfService.PageInfo page : info.pages()) {
            String thumbnail = page.thumbnailPng() == null
                ? null
                : "data:image/png;base64," + Base64.getEncoder().encodeToString(page.thumbnailPng());
            pages.add(new V0PdfInfoResponse.Page(page.number(), page.rotation(), thumbnail));
        }

        ctx.header("Cache-Control", "no-store");
        ctx.json(new V0PdfInfoResponse(info.pageCount(), pages));
    }

    private static int parsePreview(String raw) {
        if (raw == null) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "preview must be an integer between 0 and " + PdfService.MAX_PREVIEW_PAGES);
        }
    }

    // endregion

    // region rotate

    private void handleRotate(Context ctx) throws IOException {
        byte[] pdf = singleFile(ctx);
        byte[] rotated = pdfService.rotate(
            pdf, ctx.formParam("pages"), ctx.formParam("degrees"));
        sendDownload(ctx, "application/pdf", ROTATED_FILENAME, rotated);
    }

    // endregion

    // region merge

    private void handleMerge(Context ctx) throws IOException {
        var uploads = ctx.uploadedFiles(FILES_FIELD);
        if (uploads == null || uploads.isEmpty()) {
            throw new IllegalArgumentException(
                "at least one PDF is required in multipart field '" + FILES_FIELD + "'");
        }

        List<byte[]> files = new ArrayList<>(uploads.size());
        for (UploadedFile upload : uploads) {
            files.add(readBytes(upload));
        }
        List<String> pageRanges = parseStringArray(ctx.formParam("pageRanges"), "pageRanges");
        byte[] merged = pdfService.merge(files, pageRanges);
        sendDownload(ctx, "application/pdf", MERGED_FILENAME, merged);
    }

    // endregion

    // region split

    private void handleSplit(Context ctx) throws IOException {
        UploadedFile upload = singleUpload(ctx);
        byte[] pdf = readBytes(upload);
        List<String> groups = parseStringArray(ctx.formParam("groups"), "groups");
        List<PdfService.PdfPart> parts = pdfService.split(pdf, groups);

        String stem = safeStem(upload.filename());
        byte[] zip = zipParts(parts, stem);
        sendDownload(ctx, "application/zip", SPLIT_FILENAME, zip);
    }

    private static byte[] zipParts(List<PdfService.PdfPart> parts, String stem) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (PdfService.PdfPart part : parts) {
                String name = "%s-part-%03d.pdf".formatted(stem, part.index());
                zip.putNextEntry(new ZipEntry(name));
                zip.write(part.bytes());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    /**
     * Derives a safe archive entry prefix from an uploaded name. Directory
     * separators and control characters disappear, and the result cannot be
     * empty or escape the archive because the generated {@code -part-NNN.pdf}
     * suffix is always appended.
     */
    static String safeStem(String filename) {
        if (filename == null) {
            return "document";
        }

        String base = filename.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        if (base.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            base = base.substring(0, base.length() - 4);
        }

        StringBuilder cleaned = new StringBuilder();
        for (int i = 0; i < base.length() && cleaned.length() < MAX_STEM_LENGTH; i++) {
            char c = base.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '-' || c == '_') {
                cleaned.append(c);
            } else if (!cleaned.isEmpty() && cleaned.charAt(cleaned.length() - 1) != '-') {
                cleaned.append('-');
            }
        }
        while (!cleaned.isEmpty() && (cleaned.charAt(cleaned.length() - 1) == '-'
                || cleaned.charAt(cleaned.length() - 1) == '.')) {
            cleaned.setLength(cleaned.length() - 1);
        }
        return cleaned.isEmpty() ? "document" : cleaned.toString();
    }

    // endregion

    // region multipart helpers

    private static byte[] singleFile(Context ctx) throws IOException {
        return readBytes(singleUpload(ctx));
    }

    private static UploadedFile singleUpload(Context ctx) {
        var uploads = ctx.uploadedFiles(FILE_FIELD);
        if (uploads == null || uploads.isEmpty()) {
            throw new IllegalArgumentException(
                "a PDF is required in multipart field '" + FILE_FIELD + "'");
        }
        if (uploads.size() > 1) {
            throw new IllegalArgumentException(
                "send exactly one PDF in multipart field '" + FILE_FIELD + "'");
        }
        return uploads.get(0);
    }

    private static byte[] readBytes(UploadedFile upload) throws IOException {
        try (InputStream content = upload.content()) {
            return content.readAllBytes();
        }
    }

    /**
     * Reads an optional JSON array of strings. Missing means "use the default
     * for this operation"; a present value must be an array, where any element
     * may be a string or {@code null}.
     */
    private static List<String> parseStringArray(String raw, String field) {
        if (raw == null) {
            return null;
        }

        JsonNode root;
        try {
            root = JSON.readTree(raw);
        } catch (IOException e) {
            throw new IllegalArgumentException(
                field + " must be a JSON array of page ranges, e.g. [\"1-3\",\"4\"]");
        }
        if (root == null || !root.isArray()) {
            throw new IllegalArgumentException(
                field + " must be a JSON array of page ranges, e.g. [\"1-3\",\"4\"]");
        }

        List<String> values = new ArrayList<>(root.size());
        for (JsonNode element : root) {
            if (element.isNull()) {
                values.add(null);
            } else if (element.isTextual()) {
                values.add(element.textValue());
            } else {
                throw new IllegalArgumentException(
                    field + " must contain only strings (or null for all pages)");
            }
        }
        return values;
    }

    private static void sendDownload(Context ctx, String contentType, String filename, byte[] body) {
        ctx.header("Cache-Control", "no-store");
        ctx.contentType(contentType);
        ctx.header("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        ctx.result(body);
    }

    // endregion

    private static void badRequest(Context ctx, String message) {
        ctx.contentType("application/json");
        ctx.status(HttpStatus.BAD_REQUEST);
        ctx.json(ErrorResponse.of(message));
    }

    private static void serverError(Context ctx, String message) {
        ctx.contentType("application/json");
        ctx.status(HttpStatus.INTERNAL_SERVER_ERROR);
        ctx.json(ErrorResponse.of(message));
    }
}
