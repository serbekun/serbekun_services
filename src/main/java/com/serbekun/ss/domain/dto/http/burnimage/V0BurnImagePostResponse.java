package com.serbekun.ss.domain.dto.http.burnimage;

import java.util.List;

/**
 * Response for a created burn image. The {@code token} is shown only here and
 * is required to delete the image early.
 */
public record V0BurnImagePostResponse(
        String id,
        String token,
        String url,
        long expiredTime,
        String contentType,
        long size,
        List<String> devices,
        List<String> browsers,
        List<String> ipWhitelist,
        List<String> ipBlacklist) {
}
