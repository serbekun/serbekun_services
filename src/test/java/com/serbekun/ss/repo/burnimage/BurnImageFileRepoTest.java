package com.serbekun.ss.repo.burnimage;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.serbekun.ss.domain.models.BurnImage;

class BurnImageFileRepoTest {

    @TempDir
    Path tempDir;

    @Test
    void loadReturnsEmptyMapWhenFileMissingOrEmpty() throws IOException {
        assertThat(new BurnImageFileRepo(tempDir.resolve("missing.json")).load()).isEmpty();

        Path empty = tempDir.resolve("empty.json");
        Files.createFile(empty);
        assertThat(new BurnImageFileRepo(empty).load()).isEmpty();
    }

    @Test
    void loadReturnsEmptyMapOnCorruptFile() throws IOException {
        Path file = tempDir.resolve("burn_image.json");
        Files.writeString(file, "###");

        assertThat(new BurnImageFileRepo(file).load()).isEmpty();
    }

    @Test
    void saveAndLoadRoundtrip() {
        Path file = tempDir.resolve("nested/burn_image.json");
        BurnImageRepo repo = new BurnImageRepo(new HashMap<>());
        repo.addBurnImage(new BurnImage("abc1234567", "token-1", "photo.png", "image/png",
                1234L, 111L, 777L, List.of("iphone"), List.of("firefox"),
                List.of("203.0.113.0/24"), List.of()));

        BurnImageFileRepo fileRepo = new BurnImageFileRepo(file);
        fileRepo.setBurnImageReadInterface(repo);
        fileRepo.save();

        Map<String, BurnImage> loaded = new BurnImageFileRepo(file).load();
        assertThat(loaded).containsKey("abc1234567");
        BurnImage image = loaded.get("abc1234567");
        assertThat(image.token()).isEqualTo("token-1");
        assertThat(image.fileName()).isEqualTo("photo.png");
        assertThat(image.contentType()).isEqualTo("image/png");
        assertThat(image.size()).isEqualTo(1234L);
        assertThat(image.expiredTime()).isEqualTo(777L);
        assertThat(image.devices()).containsExactly("iphone");
        assertThat(image.browsers()).containsExactly("firefox");
        assertThat(image.ipWhitelist()).containsExactly("203.0.113.0/24");
    }
}
