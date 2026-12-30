package com.serbekun.ss.http.handles;

import com.serbekun.ss.http.handles.api.ApiV0KanjiHttp;
import com.serbekun.ss.service.kanji.KanjiService;

import io.javalin.Javalin;

public class KanjiRoutes implements HttpHandler {

    private final ApiV0KanjiHttp apiV0KanjiHttp;

    public KanjiRoutes(KanjiService kanjiService) {
        this.apiV0KanjiHttp = new ApiV0KanjiHttp(kanjiService);
    }

    @Override
    public void register(Javalin svr) {
        // No auth endpoint: lookup only reads the external page and stores nothing.
        svr.get("/api/v0/kanji", ctx -> apiV0KanjiHttp.handleLookup(ctx));
    }
}
