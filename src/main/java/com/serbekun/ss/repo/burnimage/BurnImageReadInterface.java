package com.serbekun.ss.repo.burnimage;

import java.util.Map;

import com.serbekun.ss.domain.models.BurnImage;

/**
 * Interface that provides {@link BurnImageFileRepo} read-only access to the
 * in-memory store.
 */
public interface BurnImageReadInterface {
    /**
     * @return All burn images keyed by their public id.
     */
    Map<String, BurnImage> getBurnImageData();
}
