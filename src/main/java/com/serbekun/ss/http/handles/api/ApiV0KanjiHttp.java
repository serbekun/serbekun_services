package com.serbekun.ss.http.handles.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.serbekun.ss.domain.dto.http.ErrorResponse;
import com.serbekun.ss.service.kanji.KanjiParseException;
import com.serbekun.ss.service.kanji.KanjiService;

import io.javalin.http.Context;
import io.javalin.http.HttpStatus;

public class ApiV0KanjiHttp {

    private static final Logger log = LoggerFactory.getLogger(ApiV0KanjiHttp.class);

    private final KanjiService kanjiService;

    public ApiV0KanjiHttp(KanjiService kanjiService) {
        this.kanjiService = kanjiService;
    }

    public void handleLookup(Context ctx) {
        try {
            ctx.json(kanjiService.lookup(ctx.queryParam("kanji")));
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST);
            ctx.json(ErrorResponse.of(e.getMessage()));
        } catch (KanjiParseException e) {
            if (e.getUpstreamStatus() != null && e.getUpstreamStatus() == HttpStatus.NOT_FOUND.getCode()) {
                ctx.status(HttpStatus.NOT_FOUND);
                ctx.json(ErrorResponse.of("Kanji not found"));
                return;
            }
            log.warn("Kanji lookup failed: {}", e.getMessage());
            log.debug("Kanji lookup failure details", e);
            ctx.status(HttpStatus.BAD_GATEWAY);
            ctx.json(ErrorResponse.of("Unable to fetch kanji data"));
        }
    }
}
