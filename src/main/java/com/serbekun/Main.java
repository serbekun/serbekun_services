package com.serbekun;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.javalin.Javalin;

import com.serbekun.ss.config.Config;
import com.serbekun.ss.config.Paths;
import com.serbekun.ss.http.ServerFactory;
import com.serbekun.ss.infrastructure.fs.ServerStorageInitializer;
import com.serbekun.ss.repo.endpointaccesstokens.EndpointsAccessTokensFileRepo;
import com.serbekun.ss.repo.endpointaccesstokens.EndpointsAccessTokensRepo;
import com.serbekun.ss.repo.linksrepo.LinkRepositoryFileRepo;
import com.serbekun.ss.repo.linksrepo.LinkRepositoryRepo;
import com.serbekun.ss.repo.burnimage.BurnImageFileRepo;
import com.serbekun.ss.repo.burnimage.BurnImageRepo;
import com.serbekun.ss.repo.burnlink.BurnLinkFileRepo;
import com.serbekun.ss.repo.burnlink.BurnLinkRepo;
import com.serbekun.ss.repo.shorturl.ShortUrlFileRepo;
import com.serbekun.ss.repo.shorturl.ShortUrlRepo;
import com.serbekun.ss.repo.uploadedfiles.UploadedFilesFileRepo;
import com.serbekun.ss.repo.uploadedfiles.UploadedFilesRepo;
import com.serbekun.ss.resources.ResourceCache;
import com.serbekun.ss.resources.ResourceLoader;
import com.serbekun.ss.service.auth.AuthService;
import com.serbekun.ss.service.auth.EndpointRegistry;
import com.serbekun.ss.service.autosave.*;
import com.serbekun.ss.service.burnimage.BurnImageCleanupService;
import com.serbekun.ss.service.burnimage.BurnImageService;
import com.serbekun.ss.service.burnlink.BurnLinkCleanupService;
import com.serbekun.ss.service.burnlink.BurnLinkService;
import com.serbekun.ss.service.cipher.CipherService;
import com.serbekun.ss.service.encoding.EncodingService;
import com.serbekun.ss.service.hash.HashService;
import com.serbekun.ss.service.id.IdService;
import com.serbekun.ss.service.json.JsonService;
import com.serbekun.ss.service.kanji.KanjiPageParser;
import com.serbekun.ss.service.kanji.KanjiService;
import com.serbekun.ss.service.linksrepo.LinkRepositoryService;
import com.serbekun.ss.service.pdf.PdfService;
import com.serbekun.ss.service.qr.QrService;
import com.serbekun.ss.service.resource.ResourcesService;
import com.serbekun.ss.service.shorturl.ShortUrlService;
import com.serbekun.ss.service.uploadedfiles.UploadedFilesCleanupService;
import com.serbekun.ss.service.uploadedfiles.UploadedFilesService;
import com.serbekun.ss.service.youtube.Youtube;
import com.serbekun.ss.service.youtube.YoutubeDomains;
import com.serbekun.ss.service.youtube.YoutubeService;


public class Main {
    
    private static final Logger log = LoggerFactory.getLogger(Main.class);
    
    /**
     * Main entry point of the application.
     * Initializes server storage, repositories, services, autosave, HTTP handlers,
     * starts Javalin server on port 8080 and autosave service.
     * Adds shutdown hook for graceful server stop.
     */
    public static void main(String[] args) {
        log.info("Starting Serbekun server...");

        // 0. Config
        Config config = loadConfig();
        Paths.init(config);

        ServerContext context = initializeApplication(config);

        startServer(context, config);

        log.info("Server started successfully on port {}", config.getPort());
    }

    /**
     * Loads the server configuration from the config file.
     * The config file path is hardcoded to avoid a circular dependency with Paths.
     * @return Loaded Config object
     * @throws RuntimeException if the config file cannot be loaded
     */
    private static Config loadConfig() {
        log.info("Loading server config");
        return Config.load(Path.of("repository", "config.json"));
    }

    /**
     * Initializes the application by setting up storage, repositories, services, and resources.
     * @param config The server configuration
     * @return ServerContext containing initialized components
     * @throws RuntimeException if any component fails to initialize
     */
    private static ServerContext initializeApplication(Config config) {
        // 1. Storage
        initializeStorage();

        // 2. Repositories + data
        Repositories repos = initializeRepositories();

        // 3. Services
        Services services = initializeServices(repos, config);

        // 4. Resources
        Resources resources = initializeResources();

        return new ServerContext(repos, services, resources);
    }

    /**
     * Initializes the server storage folders.
     */
    private static void initializeStorage() {
        log.info("Initializing server storage folders");
        new ServerStorageInitializer()
            .initialize(Path.of(Paths.Infrastructure.Fs.getServerStorageFolder()));
    }

    /**
     * Initializes the repositories for links, endpoint access tokens, local tokens, and uploaded files.
     * @return Repositories object containing all initialized repositories
     */
    private static Repositories initializeRepositories() {
        log.info("Initializing repositories");

        // 1. Link Repositories
        LinkRepositoryFileRepo linkRepositoryFileRepo = new LinkRepositoryFileRepo(Paths.LinksRepositoryConfig.getRepositoriesStorageFile());
        LinkRepositoryRepo linkRepositoryRepo = new LinkRepositoryRepo(linkRepositoryFileRepo.load());
        linkRepositoryFileRepo.setReadInterface(linkRepositoryRepo);

        // 2. Endpoint Access Tokens
        EndpointsAccessTokensFileRepo endpointsAccessTokensFileRepo = new EndpointsAccessTokensFileRepo(Paths.TokensConfig.getTokensStorageFolder());
        EndpointsAccessTokensRepo endpointsAccessTokensRepo = new EndpointsAccessTokensRepo(endpointsAccessTokensFileRepo.load());
        endpointsAccessTokensFileRepo.setEndpointsAccessTokensFileRepository(endpointsAccessTokensRepo);

        // 3. Uploaded Files
        UploadedFilesFileRepo uploadedFilesFileRepo = new UploadedFilesFileRepo(Paths.UploadedFilesConfig.getUploadedFilesStorageFile());
        UploadedFilesRepo uploadedFilesRepo = new UploadedFilesRepo(uploadedFilesFileRepo.load());
        uploadedFilesFileRepo.setUploadedFilesReadInterface(uploadedFilesRepo);

        // 4. Short URLs
        ShortUrlFileRepo shortUrlFileRepo = new ShortUrlFileRepo(Paths.ShortUrlConfig.getShortUrlStorageFile());
        ShortUrlRepo shortUrlRepo = new ShortUrlRepo(shortUrlFileRepo.load());
        shortUrlFileRepo.setShortUrlReadInterface(shortUrlRepo);

        // 5. Burn Links
        BurnLinkFileRepo burnLinkFileRepo = new BurnLinkFileRepo(Paths.BurnLinkConfig.getBurnLinkStorageFile());
        BurnLinkRepo burnLinkRepo = new BurnLinkRepo(burnLinkFileRepo.load());
        burnLinkFileRepo.setBurnLinkReadInterface(burnLinkRepo);

        // 6. Burn Images
        BurnImageFileRepo burnImageFileRepo = new BurnImageFileRepo(Paths.BurnImageConfig.getBurnImageStorageFile());
        BurnImageRepo burnImageRepo = new BurnImageRepo(burnImageFileRepo.load());
        burnImageFileRepo.setBurnImageReadInterface(burnImageRepo);

        return new Repositories(
            linkRepositoryRepo,
            linkRepositoryFileRepo,
            endpointsAccessTokensRepo,
            endpointsAccessTokensFileRepo,
            uploadedFilesRepo,
            uploadedFilesFileRepo,
            shortUrlRepo,
            shortUrlFileRepo,
            burnLinkRepo,
            burnLinkFileRepo,
            burnImageRepo,
            burnImageFileRepo
        );
    }

    /**
     * Initializes the services for endpoint registry, access tokens, links, authentication, YouTube, and uploaded files.
     * @param repos The repositories containing data for services
     * @param config The server configuration
     * @return Services object containing all initialized services
     * @throws RuntimeException if any service fails to initialize
     */
    private static Services initializeServices(Repositories repos, Config config) {
        var endpointRegistry = new EndpointRegistry();
        var linkRepositoryService = new LinkRepositoryService(repos.linkRepositoryRepo);
        var authService = new AuthService(repos.endpointsAccessTokensRepo, endpointRegistry);
        var youtube = new Youtube(
            config.getYoutubeProcessTimeoutSeconds(),
            config.getYtDlpPath(),
            config.getDenoPath()
        );
        var youtubeDomains = new YoutubeDomains(new ResourceLoader());
        var youtubeService = new YoutubeService(youtube, youtubeDomains);
        var kanjiService = new KanjiService(new KanjiPageParser("https://kanji.me/"));

        // Uploaded Files
        var uploadedFilesService = new UploadedFilesService(
                repos.uploadedFilesRepo,
                Paths.UploadedFilesConfig.getUploadedFilesRAWFolder());

        var uploadedFilesCleanupService =
            new UploadedFilesCleanupService(uploadedFilesService, 600);

        // Short URLs
        var shortUrlService = new ShortUrlService(repos.shortUrlRepo);

        // Burn Links
        var burnLinkService = new BurnLinkService(repos.burnLinkRepo);
        var burnLinkCleanupService = new BurnLinkCleanupService(burnLinkService, 600);

        // Burn Images
        var burnImageService = new BurnImageService(repos.burnImageRepo,
                Paths.BurnImageConfig.getBurnImageRawFolder());
        var burnImageCleanupService = new BurnImageCleanupService(burnImageService, 600);

        return new Services(endpointRegistry, linkRepositoryService, authService,
                youtubeService, kanjiService, uploadedFilesService, uploadedFilesCleanupService,
                shortUrlService, burnLinkService, burnLinkCleanupService,
                burnImageService, burnImageCleanupService);
    }

    /**
     * Initializes the resources for the application, including resource loader, cache, and service.
     * @return Resources object containing all initialized resources
     */
    private static Resources initializeResources() {
        log.info("Initializing resources");
        var resourceLoader = new ResourceLoader();
        var resourceCache = new ResourceCache(resourceLoader);
        var resourcesService = new ResourcesService(resourceLoader, resourceCache);

        return new Resources(resourcesService);
    }

    /**
     * Starts the Javalin server with the provided context and configuration.
     * @param ctx The server context containing initialized components
     * @param config The server configuration
     * @throws RuntimeException if the server fails to start 
    */
    private static void startServer(ServerContext ctx, Config config) {
        log.info("Initializing Javalin server");
        Javalin server = ServerFactory.create(
            config,
            ctx.resources.resourcesService,
            ctx.services.linkRepositoryService,
            new CipherService(),
            new HashService(),
            new QrService(),
            new PdfService(),
            new EncodingService(),
            new IdService(),
            new JsonService(),
            ctx.services.youtubeService,
            ctx.services.kanjiService,
            ctx.services.uploadedFilesService,
            ctx.services.shortUrlService,
            ctx.services.burnLinkService,
            ctx.services.burnImageService,
            ctx.services.authService,
            ctx.services.endpointRegistry
        );

        // Autosave
        AutosaveService autosaveService = createAndStartAutosave(ctx.repos);

        // Uploaded files expiration cleanup
        ctx.services.uploadedFilesCleanupService.start();

        // Burn links expiration cleanup
        ctx.services.burnLinkCleanupService.start();

        // Burn images expiration cleanup
        ctx.services.burnImageCleanupService.start();

        addShutdownHook(server, autosaveService,
                ctx.services.uploadedFilesCleanupService, ctx.services.burnLinkCleanupService,
                ctx.services.burnImageCleanupService);

        // Run
        server.start(config.getPort());
    }

    /**
     * Creates and starts the autosave service, registering the necessary repositories for periodic saving.
     * @param repos The repositories to be registered with the autosave service
     * @return The initialized and started AutosaveService
     */
    private static AutosaveService createAndStartAutosave(Repositories repos) {
        log.info("Initializing autosave service");
        var autosave = new AutosaveService();
        autosave.register(repos.linkRepositoryFileRepo);
        autosave.register(repos.endpointsAccessTokensFileRepo);
        autosave.register(repos.uploadedFilesFileRepo);
        autosave.register(repos.shortUrlFileRepo);
        autosave.register(repos.burnLinkFileRepo);
        autosave.register(repos.burnImageFileRepo);
        autosave.start();
        return autosave;
    }

    /**
     * Adds a shutdown hook to gracefully stop the server, autosave service, and uploaded files cleanup service on application termination.
     * @param server The Javalin server instance to be stopped
     * @param autosave The AutosaveService instance to be stopped
     * @param cleanupService The UploadedFilesCleanupService instance to be stopped
     * @param burnLinkCleanupService The BurnLinkCleanupService instance to be stopped
     */
    private static void addShutdownHook(Javalin server, AutosaveService autosave,
                                         UploadedFilesCleanupService cleanupService,
                                         BurnLinkCleanupService burnLinkCleanupService,
                                         BurnImageCleanupService burnImageCleanupService) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutting down server...");
            autosave.stop();
            cleanupService.stop();
            burnLinkCleanupService.stop();
            burnImageCleanupService.stop();
            server.stop();
        }, "shutdown-hook"));
    }

    /**
     * Container class for holding all initialized components of the server, including repositories, services, and resources.
     */
    private static final class ServerContext {
        private final Repositories repos;
        private final Services services;
        private final Resources resources;

        private ServerContext(Repositories repos, Services services, Resources resources) {
            this.repos = repos;
            this.services = services;
            this.resources = resources;
        }
    }

    /**
     * Container class for holding all initialized repository instances.
     */
    private static final class Repositories {
        private final LinkRepositoryRepo linkRepositoryRepo;
        private final LinkRepositoryFileRepo linkRepositoryFileRepo;
        private final EndpointsAccessTokensRepo endpointsAccessTokensRepo;
        private final EndpointsAccessTokensFileRepo endpointsAccessTokensFileRepo;
        private final UploadedFilesRepo uploadedFilesRepo;
        private final UploadedFilesFileRepo uploadedFilesFileRepo;
        private final ShortUrlRepo shortUrlRepo;
        private final ShortUrlFileRepo shortUrlFileRepo;
        private final BurnLinkRepo burnLinkRepo;
        private final BurnLinkFileRepo burnLinkFileRepo;
        private final BurnImageRepo burnImageRepo;
        private final BurnImageFileRepo burnImageFileRepo;

        private Repositories(
                LinkRepositoryRepo linkRepositoryRepo,
                LinkRepositoryFileRepo linkRepositoryFileRepo,
                EndpointsAccessTokensRepo endpointsAccessTokensRepo,
                EndpointsAccessTokensFileRepo endpointsAccessTokensFileRepo,
                UploadedFilesRepo uploadedFilesRepo,
                UploadedFilesFileRepo uploadedFilesFileRepo,
                ShortUrlRepo shortUrlRepo,
                ShortUrlFileRepo shortUrlFileRepo,
                BurnLinkRepo burnLinkRepo,
                BurnLinkFileRepo burnLinkFileRepo,
                BurnImageRepo burnImageRepo,
                BurnImageFileRepo burnImageFileRepo) {
            this.linkRepositoryRepo = linkRepositoryRepo;
            this.linkRepositoryFileRepo = linkRepositoryFileRepo;
            this.endpointsAccessTokensRepo = endpointsAccessTokensRepo;
            this.endpointsAccessTokensFileRepo = endpointsAccessTokensFileRepo;
            this.uploadedFilesRepo = uploadedFilesRepo;
            this.uploadedFilesFileRepo = uploadedFilesFileRepo;
            this.shortUrlRepo = shortUrlRepo;
            this.shortUrlFileRepo = shortUrlFileRepo;
            this.burnLinkRepo = burnLinkRepo;
            this.burnLinkFileRepo = burnLinkFileRepo;
            this.burnImageRepo = burnImageRepo;
            this.burnImageFileRepo = burnImageFileRepo;
        }
    }

    /**
     * Container class for holding all initialized service instances,
     * including endpoint registry, access tokens, links, authentication,
     * YouTube, and uploaded files services.
     */
    private static final class Services {
        private final EndpointRegistry endpointRegistry;
        private final LinkRepositoryService linkRepositoryService;
        private final AuthService authService;
        private final YoutubeService youtubeService;
        private final KanjiService kanjiService;
        private final UploadedFilesService uploadedFilesService;
        private final UploadedFilesCleanupService uploadedFilesCleanupService;
        private final ShortUrlService shortUrlService;
        private final BurnLinkService burnLinkService;
        private final BurnLinkCleanupService burnLinkCleanupService;
        private final BurnImageService burnImageService;
        private final BurnImageCleanupService burnImageCleanupService;

        private Services(
                EndpointRegistry endpointRegistry,
                LinkRepositoryService linkRepositoryService,
                AuthService authService,
                YoutubeService youtubeService,
                KanjiService kanjiService,
                UploadedFilesService uploadedFilesService,
                UploadedFilesCleanupService uploadedFilesCleanupService,
                ShortUrlService shortUrlService,
                BurnLinkService burnLinkService,
                BurnLinkCleanupService burnLinkCleanupService,
                BurnImageService burnImageService,
                BurnImageCleanupService burnImageCleanupService) {
            this.endpointRegistry = endpointRegistry;
            this.linkRepositoryService = linkRepositoryService;
            this.authService = authService;
            this.youtubeService = youtubeService;
            this.kanjiService = kanjiService;
            this.uploadedFilesService = uploadedFilesService;
            this.uploadedFilesCleanupService = uploadedFilesCleanupService;
            this.shortUrlService = shortUrlService;
            this.burnLinkService = burnLinkService;
            this.burnLinkCleanupService = burnLinkCleanupService;
            this.burnImageService = burnImageService;
            this.burnImageCleanupService = burnImageCleanupService;
        }
    }

    /**
     * Container class for holding all initialized resource instances,
     * including resource loader, cache, and service.
     */
    private static final class Resources {
        private final ResourcesService resourcesService;

        private Resources(
                ResourcesService resourcesService) {
            this.resourcesService = resourcesService;
        }
    }
}
