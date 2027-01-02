package com.serbekun.ss.domain.dto.http.burnimage;

/**
 * Optional request body for {@code DELETE /api/v0/burn-image/{id}} when the
 * token is not supplied as a {@code ?token=} query param.
 */
public record V0BurnImageDeleteRequest(String token) {
}
