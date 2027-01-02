package com.serbekun.ss.http.handles;

import com.serbekun.ss.config.Config;
import com.serbekun.ss.http.handles.api.ApiV0BurnImageHttp;
import com.serbekun.ss.service.auth.api.Endpoint;
import com.serbekun.ss.service.auth.api.EndpointRegistrar;
import com.serbekun.ss.service.burnimage.BurnImageService;
import com.serbekun.ss.service.resource.ResourcesService;

import io.javalin.Javalin;

/**
 * Routes for self-destructing images.
 * <p>
 * The public link lives under {@code /bi/{id}} (page) and
 * {@code /api/v0/burn-image/{id}/reveal} (burn); management lives under
 * {@code /api/v0/burn-image}.
 */
public class BurnImageRoutes implements HttpHandler {

    private final ApiV0BurnImageHttp apiV0BurnImageHttp;
    private final EndpointRegistrar endpointRegistrar;

    private final Endpoint endpointApiV0BurnImage = new Endpoint("/api/v0/burn-image");

    public BurnImageRoutes(BurnImageService burnImageService, ResourcesService resourcesService,
            Config config, EndpointRegistrar endpointRegistrar) {
        this.apiV0BurnImageHttp = new ApiV0BurnImageHttp(burnImageService, resourcesService, config);
        this.endpointRegistrar = endpointRegistrar;
    }

    @Override
    public void register(Javalin svr) {
        endpointRegistrar.register(endpointApiV0BurnImage, false);

        svr.before("/api/v0/burn-image", ctx -> ctx.attribute("endpoint", endpointApiV0BurnImage));
        svr.before("/api/v0/burn-image/{id}", ctx -> ctx.attribute("endpoint", endpointApiV0BurnImage));
        svr.before("/api/v0/burn-image/{id}/reveal", ctx -> ctx.attribute("endpoint", endpointApiV0BurnImage));

        svr.post("/api/v0/burn-image", ctx -> apiV0BurnImageHttp.handleCreate(ctx));
        svr.post("/api/v0/burn-image/{id}/reveal", ctx -> apiV0BurnImageHttp.handleReveal(ctx));
        svr.delete("/api/v0/burn-image/{id}", ctx -> apiV0BurnImageHttp.handleDelete(ctx));
        svr.get("/bi/{id}", ctx -> apiV0BurnImageHttp.handlePage(ctx));
    }
}
