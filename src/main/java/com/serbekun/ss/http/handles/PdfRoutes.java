package com.serbekun.ss.http.handles;

import com.serbekun.ss.http.handles.api.ApiV0PdfHttp;
import com.serbekun.ss.service.auth.api.Endpoint;
import com.serbekun.ss.service.auth.api.EndpointRegistrar;
import com.serbekun.ss.service.pdf.PdfService;

import io.javalin.Javalin;

/**
 * Routes for inspecting, rotating, merging and splitting PDF files.
 */
public class PdfRoutes implements HttpHandler {

    private static final String[] OPERATIONS = {"info", "rotate", "merge", "split"};

    private final ApiV0PdfHttp apiV0PdfHttp;
    private final EndpointRegistrar endpointRegistrar;

    private final Endpoint endpointApiV0Pdf = new Endpoint("/api/v0/pdf");

    public PdfRoutes(PdfService pdfService, EndpointRegistrar endpointRegistrar) {
        this.apiV0PdfHttp = new ApiV0PdfHttp(pdfService);
        this.endpointRegistrar = endpointRegistrar;
    }

    /**
     * Registers PDF routes.
     */
    @Override
    public void register(Javalin svr) {
        endpointRegistrar.register(endpointApiV0Pdf, false);

        for (String operation : OPERATIONS) {
            String path = "/api/v0/pdf/" + operation;
            svr.before(path, ctx -> ctx.attribute("endpoint", endpointApiV0Pdf));
            svr.post(path, ctx -> apiV0PdfHttp.main(ctx));
        }
    }
}
