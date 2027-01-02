package com.serbekun.ss.service.burnimage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.serbekun.ss.domain.models.BurnImage;
import com.serbekun.ss.repo.burnimage.BurnImageRepo;

class BurnImageServiceTest {

    private static final String IPHONE_SAFARI =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 "
            + "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1";
    private static final String ANDROID_CHROME =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36";

    private static final byte[] PNG = {
            (byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G',
            (byte) 0x0D, (byte) 0x0A, (byte) 0x1A, (byte) 0x0A,
            0x00, 0x00, 0x00, 0x0D
    };

    private static final long MAX_BYTES = 1024 * 1024;

    @TempDir
    Path tempDir;

    private BurnImageRepo repo;
    private Path rawDir;
    private BurnImageService service;

    @BeforeEach
    void setUp() {
        repo = new BurnImageRepo(new HashMap<>());
        rawDir = tempDir.resolve("burn-image-raw");
        service = new BurnImageService(repo, rawDir);
    }

    private BurnImage create(byte[] data, long ttl, List<String> devices,
            List<String> browsers, List<String> ipWhitelist, List<String> ipBlacklist)
            throws IOException {
        return service.create(new ByteArrayInputStream(data), "photo.png", ttl,
                devices, browsers, ipWhitelist, ipBlacklist, MAX_BYTES);
    }

    private BurnImage create(byte[] data) throws IOException {
        return create(data, 0, null, null, null, null);
    }

    // region create

    @Test
    void createStoresMetadataAndBytesWithFreshToken() throws IOException {
        BurnImage image = create(PNG);

        assertThat(image.id()).matches("[A-Za-z0-9]{10}");
        assertThat(image.token()).isNotBlank();
        assertThat(image.contentType()).isEqualTo("image/png");
        assertThat(image.size()).isEqualTo(PNG.length);
        assertThat(image.expiredTime()).isZero();
        assertThat(repo.getBurnImage(image.id())).isEqualTo(image);
        assertThat(Files.readAllBytes(rawDir.resolve(image.id()))).isEqualTo(PNG);
    }

    @Test
    void createsAllSupportedTypes() throws IOException {
        assertThat(service.create(new ByteArrayInputStream(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}),
                "x.jpg", 0, null, null, null, null, MAX_BYTES).contentType()).isEqualTo("image/jpeg");
        assertThat(service.create(new ByteArrayInputStream("GIF89a...".getBytes(StandardCharsets.US_ASCII)),
                "x.gif", 0, null, null, null, null, MAX_BYTES).contentType()).isEqualTo("image/gif");
        assertThat(service.create(new ByteArrayInputStream("RIFF____WEBPVP8 ".getBytes(StandardCharsets.US_ASCII)),
                "x.webp", 0, null, null, null, null, MAX_BYTES).contentType()).isEqualTo("image/webp");
    }

    @Test
    void createComputesExpiredTimeFromTtl() throws IOException {
        long before = System.currentTimeMillis();
        BurnImage image = create(PNG, 60, null, null, null, null);

        assertThat(image.expiredTime()).isBetween(before + 59_000, before + 61_000);
    }

    @Test
    void createRejectsNonImagesSvgAndBadOptions() {
        assertThatThrownBy(() -> create("hello".getBytes(StandardCharsets.UTF_8)))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unsupported image");
        assertThatThrownBy(() -> create("<svg xmlns=\"http://www.w3.org/2000/svg\"/>"
                .getBytes(StandardCharsets.UTF_8)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> create(PNG, -1, null, null, null, null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ttl");
        assertThatThrownBy(() -> create(PNG, 0, List.of("blackberry"), null, null, null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("device");
        assertThatThrownBy(() -> create(PNG, 0, null, List.of("netscape"), null, null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("browser");
        assertThatThrownBy(() -> create(PNG, 0, null, null, List.of("not-an-ip"), null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ipWhitelist");
    }

    @Test
    void createRejectsOversizedPayload() {
        byte[] huge = new byte[(int) MAX_BYTES + 1];
        System.arraycopy(PNG, 0, huge, 0, PNG.length);

        assertThatThrownBy(() -> create(huge))
            .isInstanceOf(BurnImageTooLargeException.class);
        assertThat(repo.getBurnImageData()).isEmpty();
    }

    @Test
    void createRejectsMissingContent() {
        assertThatThrownBy(() -> service.create(null, "x.png", 0, null, null, null, null, MAX_BYTES))
            .isInstanceOf(IllegalArgumentException.class);
    }

    // endregion

    // region reveal

    @Test
    void resolveDoesNotBurnButRevealDoesItOnce() throws IOException {
        BurnImage image = create(PNG);

        assertThat(service.resolve(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNotNull();
        assertThat(repo.getBurnImage(image.id())).isNotNull();

        BurnImageService.Revealed revealed = service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4");
        assertThat(revealed).isNotNull();
        assertThat(revealed.content()).isEqualTo(PNG);
        assertThat(revealed.image().contentType()).isEqualTo("image/png");
        assertThat(repo.getBurnImage(image.id())).isNull();
        assertThat(rawDir.resolve(image.id())).doesNotExist();
        assertThat(service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNull();
    }

    @Test
    void concurrentRevealGivesTheImageToExactlyOneCaller() throws Exception {
        BurnImage image = create(PNG);
        int callers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<BurnImageService.Revealed>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < callers; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    return service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4");
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            long winners = 0;
            for (Future<BurnImageService.Revealed> future : futures) {
                if (future.get(5, TimeUnit.SECONDS) != null) winners++;
            }
            assertThat(winners).isEqualTo(1);
            assertThat(repo.getBurnImage(image.id())).isNull();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void unknownImageResolvesAndRevealsToNull() {
        assertThat(service.resolve("doesnotexist", IPHONE_SAFARI, "1.2.3.4")).isNull();
        assertThat(service.reveal("doesnotexist", IPHONE_SAFARI, "1.2.3.4")).isNull();
    }

    @Test
    void missingFileOnDiskBurnsTheRecordAndReturnsNull() throws IOException {
        BurnImage image = create(PNG);
        Files.delete(rawDir.resolve(image.id()));

        assertThat(service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNull();
        assertThat(repo.getBurnImage(image.id())).isNull();
    }

    // endregion

    // region access rules

    @Test
    void deviceWhitelistBlocksOtherDevicesWithoutBurning() throws IOException {
        BurnImage image = create(PNG, 0, List.of("iphone"), null, null, null);

        assertThat(service.reveal(image.id(), ANDROID_CHROME, "1.2.3.4")).isNull();
        assertThat(repo.getBurnImage(image.id())).isNotNull();
        assertThat(service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNotNull();
    }

    @Test
    void browserWhitelistBlocksOtherBrowsers() throws IOException {
        BurnImage image = create(PNG, 0, null, List.of("firefox"), null, null);

        assertThat(service.reveal(image.id(), ANDROID_CHROME, "1.2.3.4")).isNull();
        assertThat(service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNull();
        assertThat(repo.getBurnImage(image.id())).isNotNull();
    }

    @Test
    void ipBlacklistAlwaysBlocksAndWhitelistRestricts() throws IOException {
        BurnImage image = create(PNG, 0, null, null,
                List.of("203.0.113.0/24"), List.of("203.0.113.7"));

        assertThat(service.resolve(image.id(), IPHONE_SAFARI, "203.0.113.7")).isNull();
        assertThat(service.resolve(image.id(), IPHONE_SAFARI, "198.51.100.1")).isNull();
        assertThat(service.resolve(image.id(), IPHONE_SAFARI, "203.0.113.8")).isNotNull();
    }

    // endregion

    // region expiry + delete

    @Test
    void expiredImageResolvesToNullAndIsRemoved() throws IOException {
        long past = System.currentTimeMillis() - 1000;
        BurnImage image = new BurnImage("expired000", "token", "photo.png", "image/png",
                PNG.length, past, past, List.of(), List.of(), List.of(), List.of());
        repo.addBurnImage(image);
        Files.write(rawDir.resolve(image.id()), PNG);

        assertThat(service.resolve(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNull();
        assertThat(service.reveal(image.id(), IPHONE_SAFARI, "1.2.3.4")).isNull();
        assertThat(repo.getBurnImage(image.id())).isNull();
        assertThat(rawDir.resolve(image.id())).doesNotExist();
    }

    @Test
    void deleteRequiresTokenAndRemovesRawFile() throws IOException {
        BurnImage image = create(PNG);

        assertThat(service.delete(image.id(), "wrong")).isEqualTo(403);
        assertThat(service.delete(image.id(), null)).isEqualTo(403);
        assertThat(service.delete("nosuchimg0", "any")).isEqualTo(404);
        assertThat(service.delete(image.id(), image.token())).isEqualTo(204);
        assertThat(repo.getBurnImage(image.id())).isNull();
        assertThat(rawDir.resolve(image.id())).doesNotExist();
    }

    @Test
    void deleteExpiredRemovesOnlyExpiredEntriesAndFiles() throws IOException {
        long past = System.currentTimeMillis() - 1000;
        long future = System.currentTimeMillis() + 60_000;
        BurnImage expired = new BurnImage("a000000000", "t", "a.png", "image/png",
                PNG.length, past, past, List.of(), List.of(), List.of(), List.of());
        BurnImage eternal = new BurnImage("b000000000", "t", "b.png", "image/png",
                PNG.length, past, 0, List.of(), List.of(), List.of(), List.of());
        BurnImage fresh = new BurnImage("c000000000", "t", "c.png", "image/png",
                PNG.length, past, future, List.of(), List.of(), List.of(), List.of());
        repo.addBurnImage(expired);
        repo.addBurnImage(eternal);
        repo.addBurnImage(fresh);
        Files.write(rawDir.resolve(expired.id()), PNG);
        Files.write(rawDir.resolve(eternal.id()), PNG);
        Files.write(rawDir.resolve(fresh.id()), PNG);

        assertThat(service.deleteExpired()).isEqualTo(1);
        assertThat(repo.getBurnImage(expired.id())).isNull();
        assertThat(rawDir.resolve(expired.id())).doesNotExist();
        assertThat(repo.getBurnImage(eternal.id())).isNotNull();
        assertThat(repo.getBurnImage(fresh.id())).isNotNull();
        assertThat(rawDir.resolve(eternal.id())).exists();
    }

    // endregion
}
