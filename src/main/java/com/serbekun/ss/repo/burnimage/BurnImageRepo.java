package com.serbekun.ss.repo.burnimage;

import java.util.Map;

import com.serbekun.ss.domain.models.BurnImage;

/**
 * In-memory repository for self-destructing image metadata, keyed by public id.
 */
public class BurnImageRepo implements BurnImageReadInterface {

    private final Map<String, BurnImage> burnImages;

    public BurnImageRepo(Map<String, BurnImage> burnImages) {
        this.burnImages = burnImages;
    }

    public synchronized boolean existsBurnImage(String id) {
        return id != null && burnImages.containsKey(id);
    }

    public synchronized void addBurnImage(BurnImage burnImage) {
        if (burnImage == null || burnImage.id() == null) {
            return;
        }
        burnImages.put(burnImage.id(), burnImage);
    }

    public synchronized BurnImage getBurnImage(String id) {
        return (id == null) ? null : burnImages.get(id);
    }

    public synchronized BurnImage removeBurnImage(String id) {
        if (id == null) {
            return null;
        }
        return burnImages.remove(id);
    }

    @Override
    public synchronized Map<String, BurnImage> getBurnImageData() {
        return Map.copyOf(burnImages);
    }
}
