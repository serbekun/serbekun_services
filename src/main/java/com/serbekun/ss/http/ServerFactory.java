package com.serbekun.ss.http;

import java.util.List;

import io.javalin.Javalin;
import io.javalin.config.SizeUnit;

import com.serbekun.ss.config.Config;
import com.serbekun.ss.domain.dto.http.ErrorResponse;
import com.serbekun.ss.http.handles.BurnImageRoutes;
import com.serbekun.ss.http.handles.BurnLinkRoutes;
import com.serbekun.ss.http.handles.CipherRoutes;
import com.serbekun.ss.http.handles.EncodingRoutes;
import com.serbekun.ss.http.handles.HashRoutes;
import com.serbekun.ss.http.handles.HttpHandler;
import com.serbekun.ss.http.handles.IdRoutes;
import com.serbekun.ss.http.handles.JsonRoutes;
import com.serbekun.ss.http.handles.KanjiRoutes;
import com.serbekun.ss.http.handles.NetworkRoutes;
import com.serbekun.ss.http.handles.PdfRoutes;
import com.serbekun.ss.http.handles.QrRoutes;
import com.serbekun.ss.http.handles.RepositoryLinksRoutes;
import com.serbekun.ss.http.handles.ShortUrlRoutes;
import com.serbekun.ss.http.handles.StaticRoutes;
import com.serbekun.ss.http.handles.UploadedFilesRoutes;
import com.serbekun.ss.http.handles.VersionRoutes;
import com.serbekun.ss.http.handles.YoutubeRoutes;
import com.serbekun.ss.http.middleware.AuthMiddleware;
import com.serbekun.ss.http.middleware.CharsetMiddleware;
import com.serbekun.ss.service.auth.AuthService;
import com.serbekun.ss.service.auth.api.EndpointRegistrar;
import com.serbekun.ss.service.burnimage.BurnImageService;
import com.serbekun.ss.service.burnlink.BurnLinkService;
import com.serbekun.ss.service.cipher.CipherService;
import com.serbekun.ss.service.encoding.EncodingService;
import com.serbekun.ss.service.hash.HashService;
import com.serbekun.ss.service.id.IdService;
import com.serbekun.ss.service.json.JsonService;
import com.serbekun.ss.service.kanji.KanjiService;
import com.serbekun.ss.service.linksrepo.LinkRepositoryService;
import com.serbekun.ss.service.pdf.PdfService;
import com.serbekun.ss.service.qr.QrService;
import com.serbekun.ss.service.resource.ResourcesService;
import com.serbekun.ss.service.shorturl.ShortUrlService;
import com.serbekun.ss.service.uploadedfiles.UploadedFilesService;
import com.serbekun.ss.service.youtube.YoutubeService;

/**
 * App factory: builds a Javalin instance with all middleware and handlers
 * registered. The single authoritative list of handlers lives here — to add
 * a new endpoint, create a class implementing {@link HttpHandler} and add it
 * to the list below, nothing else. Reused by Main and the integration tests
 * so they never drift apart.
 */
public final class ServerFactory {

    private ServerFactory() {
    }

    public static Javalin create(Config config,
            ResourcesService resourcesService,
            LinkRepositoryService linkRepositoryService,
            CipherService cipherService,
            HashService hashService,
            QrService qrService,
            PdfService pdfService,
            EncodingService encodingService,
            IdService idService,
            JsonService jsonService,
            YoutubeService youtubeService,
            KanjiService kanjiService,
            UploadedFilesService uploadedFilesService,
            ShortUrlService shortUrlService,
            BurnLinkService burnLinkService,
            BurnImageService burnImageService,
            AuthService authService,
            EndpointRegistrar endpointRegistrar) {

        Javalin server = Javalin.create(javalinConfig -> {
            javalinConfig.http.maxRequestSize = config.getUploadFileMaxSizeBytes() + 1024L * 1024L;
            javalinConfig.jetty.multipartConfig.maxFileSize(config.getUploadFileMaxSizeMb(), SizeUnit.MB);
        });

        List<HttpHandler> handlers = List.of(
            new StaticRoutes(resourcesService, endpointRegistrar),
            new CipherRoutes(cipherService, endpointRegistrar),
            new HashRoutes(hashService, endpointRegistrar),
            new QrRoutes(qrService, endpointRegistrar),
            new PdfRoutes(pdfService, endpointRegistrar),
            new EncodingRoutes(encodingService, endpointRegistrar),
            new IdRoutes(idService, endpointRegistrar),
            new JsonRoutes(jsonService, endpointRegistrar),
            new RepositoryLinksRoutes(linkRepositoryService, endpointRegistrar),
            new YoutubeRoutes(youtubeService),
            new KanjiRoutes(kanjiService),
            new UploadedFilesRoutes(uploadedFilesService, config, endpointRegistrar),
            new ShortUrlRoutes(shortUrlService, qrService, endpointRegistrar),
            new BurnLinkRoutes(burnLinkService, resourcesService, endpointRegistrar),
            new BurnImageRoutes(burnImageService, resourcesService, config, endpointRegistrar),
            new VersionRoutes(endpointRegistrar),
            new NetworkRoutes()
        );

        InitHttp initHttp = new InitHttp(new CharsetMiddleware(), handlers, new AuthMiddleware(authService));
        initHttp.register(server);

        // Jetty rejects a multipart part larger than maxFileSize before the
        // handler runs; answer 413 instead of the default 500.
        server.exception(IllegalStateException.class, (e, ctx) -> {
            String message = e.getMessage();
            if (message != null && message.contains("exceeds max filesize")) {
                ctx.status(413);
                ctx.json(ErrorResponse.of("File is larger than the configured upload limit"));
            } else {
                ctx.status(500);
                ctx.json(ErrorResponse.of("Internal server error"));
            }
        });

        return server;
    }
}
