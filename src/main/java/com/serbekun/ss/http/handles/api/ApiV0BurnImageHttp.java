package com.serbekun.ss.http.handles.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.http.UploadedFile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.serbekun.ss.config.Config;
import com.serbekun.ss.domain.dto.http.ErrorResponse;
import com.serbekun.ss.domain.dto.http.burnimage.V0BurnImageDeleteRequest;
import com.serbekun.ss.domain.dto.http.burnimage.V0BurnImagePostResponse;
import com.serbekun.ss.domain.models.BurnImage;
import com.serbekun.ss.service.burnimage.BurnImageService;
import com.serbekun.ss.service.burnimage.BurnImageService.Revealed;
import com.serbekun.ss.service.burnimage.BurnImageTooLargeException;
import com.serbekun.ss.service.resource.ResourcesService;

/**
 * HTTP handler for self-destructing images.
 * <p>
 * {@code GET /bi/{id}} serves the reveal page but never burns. Only
 * {@code POST /api/v0/burn-image/{id}/reveal} burns, so link-preview fetchers
 * that merely GET the URL cannot destroy the image. Missing, expired, already
 * burned and access-blocked all answer with the same 404.
 */
public class ApiV0BurnImageHttp {

    private static final Logger log = LoggerFactory.getLogger(ApiV0BurnImageHttp.class);

    /** Static page that carries the reveal button. */
    private static final String REVEAL_PAGE = "burn_image_reveal.html";

    /** Placeholder replaced with the link id in the reveal page. */
    private static final String ID_PLACEHOLDER = "__BURN_IMAGE_ID__";

    private final BurnImageService service;
    private final ResourcesService resourcesService;
    private final Config config;

    public ApiV0BurnImageHttp(BurnImageService service, ResourcesService resourcesService,
            Config config) {
        this.service = service;
        this.resourcesService = resourcesService;
        this.config = config;
    }

    // region create

    /**
     * {@code POST /api/v0/burn-image} — upload an image and create its burn link.
     */
    public void handleCreate(Context ctx) {
        ctx.contentType("application/json");

        UploadedFile uploaded = singleUploadedFile(ctx);
        if (uploaded == null) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of("A single image is required (field name 'file')"));
            return;
        }
        if (uploaded.size() > config.getUploadFileMaxSizeBytes()) {
            ctx.status(HttpStatus.CONTENT_TOO_LARGE);
            ctx.json(ErrorResponse.of("Image is larger than the configured upload limit"));
            return;
        }

        String name = ctx.formParam("name");
        if (name == null || name.isBlank()) {
            name = uploaded.filename();
        }

        long ttl;
        try {
            ttl = parseTtl(ctx.formParam("ttl"));
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of(e.getMessage()));
            return;
        }

        String baseUrl;
        try {
            baseUrl = RequestUrls.resolveBaseUrl(ctx, ctx.formParam("baseUrl"));
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of(e.getMessage()));
            return;
        }

        BurnImage image;
        try {
            image = service.create(
                    uploaded.content(),
                    name,
                    ttl,
                    formList(ctx, "devices"),
                    formList(ctx, "browsers"),
                    formList(ctx, "ipWhitelist"),
                    formList(ctx, "ipBlacklist"),
                    config.getUploadFileMaxSizeBytes());
        } catch (BurnImageTooLargeException e) {
            ctx.status(HttpStatus.CONTENT_TOO_LARGE);
            ctx.json(ErrorResponse.of(e.getMessage()));
            return;
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of(e.getMessage()));
            return;
        } catch (IOException e) {
            log.error("Failed to store burn image", e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR);
            ctx.json(ErrorResponse.of("Failed to store image"));
            return;
        }

        ctx.status(HttpStatus.CREATED);
        ctx.json(new V0BurnImagePostResponse(
                image.id(),
                image.token(),
                baseUrl + "/bi/" + image.id(),
                image.expiredTime(),
                image.contentType(),
                image.size(),
                image.devices(),
                image.browsers(),
                image.ipWhitelist(),
                image.ipBlacklist()));
    }

    // endregion

    // region page

    /**
     * {@code GET /bi/{id}} — serve the reveal page without burning.
     */
    public void handlePage(Context ctx) {
        ctx.header("Cache-Control", "no-store");

        String id = pathParam(ctx, "id");
        if (id == null) {
            writeNotFound(ctx);
            return;
        }

        BurnImage image = service.resolve(id, ctx.header("User-Agent"), ClientIps.resolve(ctx));
        if (image == null) {
            writeNotFound(ctx);
            return;
        }

        String html = resourcesService.getHtml(REVEAL_PAGE);
        if (html == null) {
            log.error("Reveal page {} is missing from resources", REVEAL_PAGE);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR);
            ctx.json(ErrorResponse.of("Reveal page unavailable"));
            return;
        }

        ctx.html(html.replace(ID_PLACEHOLDER, escapeHtml(id)));
    }

    // endregion

    // region reveal

    /**
     * {@code POST /api/v0/burn-image/{id}/reveal} — burn the image and return
     * its raw bytes.
     */
    public void handleReveal(Context ctx) {
        String id = pathParam(ctx, "id");
        if (id == null) {
            writeNotFound(ctx);
            return;
        }

        Revealed revealed = service.reveal(id, ctx.header("User-Agent"), ClientIps.resolve(ctx));
        if (revealed == null) {
            writeNotFound(ctx);
            return;
        }

        ctx.status(HttpStatus.OK);
        ctx.header("Content-Type", revealed.image().contentType());
        ctx.header("Cache-Control", "no-store");
        ctx.header("X-Content-Type-Options", "nosniff");
        ctx.result(revealed.content());
    }

    // endregion

    // region delete

    /**
     * {@code DELETE /api/v0/burn-image/{id}} — remove the image early. Requires
     * the token issued at creation time.
     */
    public void handleDelete(Context ctx) {
        ctx.contentType("application/json");

        String id = pathParam(ctx, "id");
        if (id == null) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of("id path parameter is required"));
            return;
        }

        String token = ctx.queryParam("token");
        if (token == null) {
            V0BurnImageDeleteRequest body = parseBody(ctx, V0BurnImageDeleteRequest.class);
            if (body != null) {
                token = body.token();
            }
        }

        switch (service.delete(id, token)) {
            case 404 -> {
                ctx.status(HttpStatus.NOT_FOUND);
                ctx.json(ErrorResponse.of("Burn image not found"));
            }
            case 403 -> {
                ctx.status(HttpStatus.FORBIDDEN);
                ctx.json(ErrorResponse.of("Invalid token"));
            }
            default -> ctx.status(HttpStatus.NO_CONTENT);
        }
    }

    // endregion

    // region helpers

    private void writeNotFound(Context ctx) {
        ctx.contentType("application/json");
        ctx.status(HttpStatus.NOT_FOUND);
        ctx.json(ErrorResponse.of("Burn image not found"));
    }

    private static long parseTtl(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("ttl must be a number of seconds");
        }
    }

    /**
     * Reads a list form field: repeated parameters are collected, and each value
     * may itself carry a comma- or newline-separated list.
     */
    private static List<String> formList(Context ctx, String name) {
        List<String> raw = ctx.formParams(name);
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String value : raw) {
            if (value == null) {
                continue;
            }
            for (String part : value.split("[,\\n\\r]+")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    result.add(trimmed);
                }
            }
        }
        return result;
    }

    private static UploadedFile singleUploadedFile(Context ctx) {
        var files = ctx.uploadedFiles("file");
        if (files == null || files.isEmpty()) {
            return null;
        }
        return files.get(0);
    }

    private <T> T parseBody(Context ctx, Class<T> clazz) {
        try {
            return ctx.bodyAsClass(clazz);
        } catch (Exception e) {
            return null;
        }
    }

    private String pathParam(Context ctx, String name) {
        return ctx.pathParamMap().get(name);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    // endregion
}
