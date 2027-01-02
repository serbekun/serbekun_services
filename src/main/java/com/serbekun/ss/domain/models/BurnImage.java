package com.serbekun.ss.domain.models;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Metadata of a self-destructing image served exactly once.
 * <p>
 * The {@code id} is the public code carried in the link ({@code /bi/{id}}).
 * The {@code token} is a separate secret issued at creation time and required
 * to delete the record early. The image bytes themselves are stored separately
 * on disk under the raw burn-image folder and are never part of this JSON.
 * {@code expiredTime} is an absolute epoch-millisecond deadline where {@code 0}
 * means "never".
 * <p>
 * Access can be restricted by device type, browser and client IP, mirroring
 * {@link BurnLink}.
 */
public class BurnImage {

    private final String id;
    private final String token;
    private final String fileName;
    private final String contentType;
    private final long size;
    private final long createdTime;
    private final long expiredTime;
    private final List<String> devices;
    private final List<String> browsers;
    private final List<String> ipWhitelist;
    private final List<String> ipBlacklist;

    @JsonCreator
    public BurnImage(
            @JsonProperty("id") String id,
            @JsonProperty("token") String token,
            @JsonProperty("file_name") String fileName,
            @JsonProperty("content_type") String contentType,
            @JsonProperty("size") long size,
            @JsonProperty("created_time") long createdTime,
            @JsonProperty("expired_time") long expiredTime,
            @JsonProperty("devices") List<String> devices,
            @JsonProperty("browsers") List<String> browsers,
            @JsonProperty("ip_whitelist") List<String> ipWhitelist,
            @JsonProperty("ip_blacklist") List<String> ipBlacklist) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id is required");
        if (contentType == null || contentType.isBlank()) throw new IllegalArgumentException("contentType is required");
        this.id = id;
        this.token = token;
        this.fileName = fileName;
        this.contentType = contentType;
        this.size = size;
        this.createdTime = createdTime;
        this.expiredTime = expiredTime;
        this.devices = devices == null ? List.of() : List.copyOf(devices);
        this.browsers = browsers == null ? List.of() : List.copyOf(browsers);
        this.ipWhitelist = ipWhitelist == null ? List.of() : List.copyOf(ipWhitelist);
        this.ipBlacklist = ipBlacklist == null ? List.of() : List.copyOf(ipBlacklist);
    }

    @JsonProperty("id")
    public String id() { return id; }

    @JsonProperty("token")
    public String token() { return token; }

    @JsonProperty("file_name")
    public String fileName() { return fileName; }

    @JsonProperty("content_type")
    public String contentType() { return contentType; }

    @JsonProperty("size")
    public long size() { return size; }

    @JsonProperty("created_time")
    public long createdTime() { return createdTime; }

    @JsonProperty("expired_time")
    public long expiredTime() { return expiredTime; }

    @JsonProperty("devices")
    public List<String> devices() { return devices; }

    @JsonProperty("browsers")
    public List<String> browsers() { return browsers; }

    @JsonProperty("ip_whitelist")
    public List<String> ipWhitelist() { return ipWhitelist; }

    @JsonProperty("ip_blacklist")
    public List<String> ipBlacklist() { return ipBlacklist; }

    @Override public boolean equals(Object o) {
        return (o instanceof BurnImage) && id.equals(((BurnImage) o).id);
    }

    @Override public int hashCode() {
        return id.hashCode();
    }
}
