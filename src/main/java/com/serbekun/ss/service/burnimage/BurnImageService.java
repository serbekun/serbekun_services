package com.serbekun.ss.service.burnimage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.serbekun.ss.domain.models.BurnImage;
import com.serbekun.ss.repo.burnimage.BurnImageRepo;
import com.serbekun.ss.service.burnlink.BurnAccessPolicy;
import com.serbekun.ss.service.security.Secrets;

/**
 * Business logic for self-destructing images: create, resolve (without
 * burning), reveal (burn exactly once) and delete.
 * <p>
 * Like {@code BurnLinkService}, the image only burns on {@link #reveal}, never
 * on {@link #resolve}, so link-preview fetchers that only issue a GET cannot
 * consume it before a human opens it. Reveal is synchronized, so of two
 * concurrent visitors exactly one receives the bytes.
 * <p>
 * The bytes live on disk under the raw folder keyed by the generated public id;
 * the repository holds metadata only. Only raster image formats are accepted —
 * SVG is rejected on purpose because it could carry executable script when
 * served inline from this origin.
 */
public class BurnImageService {

    private static final Logger log = LoggerFactory.getLogger(BurnImageService.class);

    /** Characters used to build public ids (base62). */
    private static final String ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    /** Length of generated public ids. */
    private static final int ID_LENGTH = 10;

    private static final byte[] PNG_MAGIC = {
            (byte) 0x89, (byte) 0x50, (byte) 0x4E, (byte) 0x47,
            (byte) 0x0D, (byte) 0x0A, (byte) 0x1A, (byte) 0x0A
    };

    private final BurnImageRepo repo;
    private final Path rawDir;
    private final SecureRandom random = new SecureRandom();

    public BurnImageService(BurnImageRepo repo, Path rawDir) {
        this.repo = repo;
        this.rawDir = rawDir;
        ensureRawDir();
    }

    /** Result of a successful reveal: metadata plus the image bytes. */
    public record Revealed(BurnImage image, byte[] content) {
    }

    private void ensureRawDir() {
        try {
            Files.createDirectories(rawDir);
        } catch (IOException e) {
            log.error("Failed to create burn-image raw directory: {}", rawDir, e);
        }
    }

    /**
     * Creates a burn image: validates the image bytes, stores them on disk and
     * adds the metadata record. The content type is sniffed from magic bytes,
     * never trusted from the caller.
     *
     * @param ttlSeconds {@code 0} or less means it never expires
     * @param maxBytes maximum accepted payload size
     * @throws IllegalArgumentException on bad ttl/access rules or unsupported image data
     * @throws BurnImageTooLargeException when the payload exceeds {@code maxBytes}
     */
    public synchronized BurnImage create(InputStream content, String fileName, long ttlSeconds,
            List<String> devices, List<String> browsers,
            List<String> ipWhitelist, List<String> ipBlacklist,
            long maxBytes) throws IOException {
        if (content == null) {
            throw new IllegalArgumentException("image file is required");
        }
        if (ttlSeconds < 0) {
            throw new IllegalArgumentException("ttl must not be negative");
        }
        BurnAccessPolicy policy = BurnAccessPolicy.of(devices, browsers, ipWhitelist, ipBlacklist);

        byte[] bytes = readBounded(content, maxBytes);
        String contentType = detectContentType(bytes);
        if (contentType == null) {
            throw new IllegalArgumentException(
                    "unsupported image format (allowed: png, jpeg, gif, webp)");
        }

        long expiredTime = ttlSeconds > 0
                ? System.currentTimeMillis() + ttlSeconds * 1000L
                : 0;

        String id = generateUniqueId();
        String token = UUID.randomUUID().toString();
        String safeName = (fileName == null || fileName.isBlank()) ? null : fileName;

        Files.createDirectories(rawDir);
        Files.write(rawDir.resolve(id), bytes);

        BurnImage image = new BurnImage(
                id,
                token,
                safeName,
                contentType,
                bytes.length,
                System.currentTimeMillis(),
                expiredTime,
                policy.devices(),
                policy.browsers(),
                policy.ipWhitelist(),
                policy.ipBlacklist());

        repo.addBurnImage(image);
        log.info("Created burn image id={} type={} size={} ttl={}s devices={} browsers={} ips={}/{}",
                id, contentType, bytes.length, ttlSeconds, policy.devices(), policy.browsers(),
                policy.ipWhitelist().size(), policy.ipBlacklist().size());
        return image;
    }

    /**
     * Resolves an image for the reveal page without burning it. Returns null
     * when the record is missing, expired or the caller is blocked — the cases
     * are deliberately indistinguishable.
     */
    public synchronized BurnImage resolve(String id, String userAgent, String clientIp) {
        BurnImage image = liveImage(id);
        if (image == null || !allows(image, userAgent, clientIp)) {
            return null;
        }
        return image;
    }

    /**
     * Burns an image and returns its metadata and bytes, or null when it is
     * missing, expired, already burned or the caller is not allowed. Only a
     * successful reveal removes the record, so a blocked visitor cannot destroy
     * the image for the intended recipient.
     */
    public synchronized Revealed reveal(String id, String userAgent, String clientIp) {
        BurnImage image = liveImage(id);
        if (image == null || !allows(image, userAgent, clientIp)) {
            return null;
        }

        byte[] content;
        try {
            Path source = rawDir.resolve(image.id());
            if (!Files.exists(source)) {
                discard(image);
                return null;
            }
            content = Files.readAllBytes(source);
        } catch (IOException e) {
            log.error("Failed to read burn image bytes id={}", id, e);
            discard(image);
            return null;
        }

        discard(image);
        log.info("Burned image id={}", id);
        return new Revealed(image, content);
    }

    /**
     * @return HTTP-like status: 204 on success, 403 on token mismatch, 404 if
     *         not found or already expired.
     */
    public synchronized int delete(String id, String token) {
        BurnImage existing = liveImage(id);
        if (existing == null) {
            return 404;
        }
        if (!Secrets.constantTimeEquals(token, existing.token())) {
            return 403;
        }
        discard(existing);
        log.info("Deleted burn image id={}", id);
        return 204;
    }

    /**
     * Removes every image whose deadline has passed. Images with
     * {@code expiredTime == 0} never expire.
     *
     * @return the number of removed images
     */
    public synchronized int deleteExpired() {
        long now = System.currentTimeMillis();
        int removed = 0;
        for (BurnImage image : repo.getBurnImageData().values()) {
            if (image.expiredTime() > 0 && image.expiredTime() < now) {
                discard(image);
                removed++;
                log.info("Removed expired burn image id={}", image.id());
            }
        }
        if (removed > 0) {
            log.info("Cleaned up {} expired burn image(s)", removed);
        }
        return removed;
    }

    private BurnImage liveImage(String id) {
        BurnImage image = repo.getBurnImage(id);
        if (image == null) {
            return null;
        }
        if (image.expiredTime() > 0 && System.currentTimeMillis() >= image.expiredTime()) {
            discard(image);
            log.info("Removed expired burn image id={}", id);
            return null;
        }
        return image;
    }

    private boolean allows(BurnImage image, String userAgent, String clientIp) {
        return BurnAccessPolicy.fromStored(
                image.devices(), image.browsers(), image.ipWhitelist(), image.ipBlacklist())
                .allows(userAgent, clientIp);
    }

    /**
     * Removes metadata first and then the raw file best-effort. The record must
     * never survive a burn even if the filesystem delete fails, otherwise the
     * image could be served twice; an orphaned file is only a disk-space leak.
     */
    private void discard(BurnImage image) {
        repo.removeBurnImage(image.id());
        try {
            Files.deleteIfExists(rawDir.resolve(image.id()));
        } catch (IOException e) {
            log.error("Failed to delete raw burn image id={}", image.id(), e);
        }
    }

    private byte[] readBounded(InputStream content, long maxBytes) throws IOException {
        long limit = maxBytes > 0 ? maxBytes : Long.MAX_VALUE;
        long cap = Math.min(limit, Integer.MAX_VALUE - 8L);
        byte[] data = content.readNBytes((int) Math.min(cap + 1, Integer.MAX_VALUE));
        if ((long) data.length > limit) {
            throw new BurnImageTooLargeException("Image is larger than the upload limit");
        }
        return data;
    }

    private static String detectContentType(byte[] data) {
        if (data == null || data.length < 4) {
            return null;
        }
        if (startsWith(data, PNG_MAGIC)) {
            return "image/png";
        }
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xFF
                && (data[1] & 0xFF) == 0xD8
                && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data.length >= 6
                && startsWith(data, "GIF87a".getBytes(StandardCharsets.US_ASCII))
                || data.length >= 6
                && startsWith(data, "GIF89a".getBytes(StandardCharsets.US_ASCII))) {
            return "image/gif";
        }
        if (data.length >= 12
                && startsWith(data, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && matchesAt(data, 8, "WEBP".getBytes(StandardCharsets.US_ASCII))) {
            return "image/webp";
        }
        return null;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return matchesAt(data, 0, prefix);
    }

    private static boolean matchesAt(byte[] data, int offset, byte[] expected) {
        if (offset + expected.length > data.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (data[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private String generateUniqueId() {
        String id;
        do {
            id = randomId();
        } while (repo.existsBurnImage(id));
        return id;
    }

    private String randomId() {
        StringBuilder sb = new StringBuilder(ID_LENGTH);
        for (int i = 0; i < ID_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
