package com.serbekun.ss.repo.burnimage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.serbekun.ss.domain.models.BurnImage;
import com.serbekun.ss.service.autosave.interfaces.AutoSavable;

/**
 * JSON-file persistence for {@link BurnImage} metadata records.
 */
public class BurnImageFileRepo implements AutoSavable {

    private static final Logger log = LoggerFactory.getLogger(BurnImageFileRepo.class);

    private final Path file;
    private final ObjectMapper mapper = new ObjectMapper();
    private BurnImageReadInterface burnImageReadInterface;

    public BurnImageFileRepo(Path file) {
        this.file = file;
    }

    public void setBurnImageReadInterface(BurnImageReadInterface burnImageReadInterface) {
        this.burnImageReadInterface = burnImageReadInterface;
    }

    public Map<String, BurnImage> load() {
        File f = file.toFile();

        if (!Files.exists(file) || f.length() == 0) {
            log.info("File does not exist or is empty. Starting with empty storage.");
            return new LinkedHashMap<>();
        }

        try {
            return mapper.readValue(f, new TypeReference<Map<String, BurnImage>>() {});
        } catch (IOException e) {
            log.error("Failed to load burn images from {}", file, e);
            return new LinkedHashMap<>();
        }
    }

    @Override
    public void save() {
        if (burnImageReadInterface == null) {
            log.error("burnImageReadInterface Object is null cannot save data");
            log.error("Setup burnImageReadInterface use setBurnImageReadInterface()");
            return;
        }

        try {
            Files.createDirectories(file.getParent());
            mapper.writerWithDefaultPrettyPrinter()
                  .writeValue(file.toFile(), burnImageReadInterface.getBurnImageData());

            log.debug("Successfully saved {} burn images", burnImageReadInterface.getBurnImageData().size());
        } catch (IOException e) {
            log.error("Failed to save burn images to {}", file, e);
        }
    }
}
