package com.serbekun.ss.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * COnfig class load config of the from file and create config 
 * file with defaults value if config file not found.
 */
public class Config {

    // region Fields

    // region Dependencies
    /** {@link org.slf4j.LoggerFactory} object for logging. */
    private static final Logger log = LoggerFactory.getLogger(Config.class);

    /** {@link com.fasterxml.jackson.databind.ObjectMapper} for serialize and deserialize json. */
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final int BYTES_PER_MEGABYTE = 1024 * 1024;
    private static final int DEFAULT_UPLOAD_FILE_MAX_SIZE_MB = 20;
    // endregion

    // region Config value
    
    /** Server port value */
    private final int port;
    /** Server max upload file size value in megabytes */
    private final int uploadFileMaxSizeMb;

    /** How many time server can download videos from youtube */
    private final long youtubeProcessTimeoutSeconds;
    /** Path to yt-dlp */
    private final String ytDlpPath;
    /** Path to deno */
    private final String denoPath;

    /** Path to the server storage folder. */
    private final String repositoryFolder;
    /** Path to the links repositories storage file. */
    private final String linksRepositoriesStorageFile;
    /** Path to the endpoint access tokens storage file. */
    private final String tokensStorageFile;
    /** Path to the folder where raw uploaded files are stored. */
    private final String uploadedFilesRawFolder;
    /** Path to the uploaded files metadata storage file. */
    private final String uploadedFilesStorageFile;
    /** Path to the short URL storage file. */
    private final String shortUrlStorageFile;
    /** Path to the burn link storage file. */
    private final String burnLinkStorageFile;
    /** Path to the burn image storage file. */
    private final String burnImageStorageFile;
    /** Path to the folder where raw burn image bytes are stored. */
    private final String burnImageRawFolder;
    /** Path to the YouTube cookies file. */
    private final String youtubeCookiesFile;

    // endregion
    // endregion 

    // region Methods

    @JsonCreator
    public Config(@JsonProperty("port") int port,
    @JsonProperty("upload_file_max_size_mb") Integer uploadFileMaxSizeMb,
    @JsonProperty("upload_file_max_size") Integer legacyUploadFileMaxSizeBytes,
    @JsonProperty("youtube_process_timeout_seconds") long youtubeProcessTimeoutSeconds,
    @JsonProperty("yt_dlp_path") String ytDlpPath,
    @JsonProperty("deno_path") String denoPath,
    @JsonProperty("repository_folder") String repositoryFolder,
    @JsonProperty("links_repositories_storage_file") String linksRepositoriesStorageFile,
    @JsonProperty("tokens_storage_file") String tokensStorageFile,
    @JsonProperty("uploaded_files_raw_folder") String uploadedFilesRawFolder,
    @JsonProperty("uploaded_files_storage_file") String uploadedFilesStorageFile,
    @JsonProperty("short_url_storage_file") String shortUrlStorageFile,
    @JsonProperty("burn_link_storage_file") String burnLinkStorageFile,
    @JsonProperty("burn_image_storage_file") String burnImageStorageFile,
    @JsonProperty("burn_image_raw_folder") String burnImageRawFolder,
    @JsonProperty("youtube_cookies_file") String youtubeCookiesFile
) {
        this.port = port;
        this.uploadFileMaxSizeMb = resolveUploadFileMaxSizeMb(uploadFileMaxSizeMb, legacyUploadFileMaxSizeBytes);
        this.youtubeProcessTimeoutSeconds = youtubeProcessTimeoutSeconds;
        this.ytDlpPath = ytDlpPath;
        this.denoPath = denoPath;
        this.repositoryFolder = repositoryFolder;
        this.linksRepositoriesStorageFile = linksRepositoriesStorageFile;
        this.tokensStorageFile = tokensStorageFile;
        this.uploadedFilesRawFolder = uploadedFilesRawFolder;
        this.uploadedFilesStorageFile = uploadedFilesStorageFile;
        this.shortUrlStorageFile = shortUrlStorageFile;
        this.burnLinkStorageFile = burnLinkStorageFile;
        this.burnImageStorageFile = burnImageStorageFile;
        this.burnImageRawFolder = burnImageRawFolder;
        this.youtubeCookiesFile = youtubeCookiesFile;
    }

    // region Getters

    /** @return Server http bind port */
    @JsonProperty("port")
    public int getPort() { return port; }

    /** @return Server upload file max size in megabytes */
    @JsonProperty("upload_file_max_size_mb")
    public int getUploadFileMaxSizeMb() { return uploadFileMaxSizeMb; }

    /** @return Server upload file max size in bytes */
    @JsonIgnore
    public long getUploadFileMaxSizeBytes() { return (long) uploadFileMaxSizeMb * BYTES_PER_MEGABYTE; }

    /** @return Youtube process timeout in seconds */
    @JsonProperty("youtube_process_timeout_seconds")
    public long getYoutubeProcessTimeoutSeconds() { return youtubeProcessTimeoutSeconds; }

    /** @return Path to yt-dlp */
    @JsonProperty("yt_dlp_path")
    public String getYtDlpPath() { return ytDlpPath; }

    /** @return Path to deno */
    @JsonProperty("deno_path")
    public String getDenoPath() { return denoPath; }

    /** @return Path to the server storage folder */
    @JsonProperty("repository_folder")
    public String getRepositoryFolder() { return repositoryFolder; }

    /** @return Path to the links repositories storage file */
    @JsonProperty("links_repositories_storage_file")
    public String getLinksRepositoriesStorageFile() { return linksRepositoriesStorageFile; }

    /** @return Path to the endpoint access tokens storage file */
    @JsonProperty("tokens_storage_file")
    public String getTokensStorageFile() { return tokensStorageFile; }

    /** @return Path to the folder where raw uploaded files are stored */
    @JsonProperty("uploaded_files_raw_folder")
    public String getUploadedFilesRawFolder() { return uploadedFilesRawFolder; }

    /** @return Path to the uploaded files metadata storage file */
    @JsonProperty("uploaded_files_storage_file")
    public String getUploadedFilesStorageFile() { return uploadedFilesStorageFile; }

    /** @return Path to the short URL storage file */
    @JsonProperty("short_url_storage_file")
    public String getShortUrlStorageFile() { return shortUrlStorageFile; }

    /** @return Path to the burn link storage file */
    @JsonProperty("burn_link_storage_file")
    public String getBurnLinkStorageFile() { return burnLinkStorageFile; }

    /** @return Path to the burn image storage file */
    @JsonProperty("burn_image_storage_file")
    public String getBurnImageStorageFile() { return burnImageStorageFile; }

    /** @return Path to the folder where raw burn image bytes are stored */
    @JsonProperty("burn_image_raw_folder")
    public String getBurnImageRawFolder() { return burnImageRawFolder; }

    /** @return Path to the YouTube cookies file */
    @JsonProperty("youtube_cookies_file")
    public String getYoutubeCookiesFile() { return youtubeCookiesFile; }

    // endregion
    
    // region FS
    
    /**
     * 
     * Load {@link Config} object from file
     * 
     * <p> Load file contents by path in given params after
     * deserialize json to {@link Config} Object </p>
     * 
     * @param file
     * @return {@link Config} object 
    */
    public static Config load(Path file) {
       File f = file.toFile();
       
       // check is file exist
       // if file not exist
       // create Config with defaults values
       // using defaultConfig();
       // and save to file
       if (!f.exists()) {
           log.info("Config file not found, creating default config at {}", file);
           Config defaults = defaultConfig();
           save(defaults, f);
           return defaults;
        }
        
        // try to deserialize json from file
        // if deserializing was not successfully
        // create Config with defaults values
        // and save to file
        try {
            return mapper.readValue(f, Config.class);
        } catch (IOException e) {
            log.error("Error reading config file: {}", e.getMessage());
            log.info("Falling back to default config");
            return defaultConfig();
        }
    }
    
    /**
     * 
     * Save config 
     * 
     * @param config {@link Config}
     * @param file
     */
    private static void save(Config config, File file) {
        // try serialize Config object to json and save to file
        // if doing this was not successfully just show error log message
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            mapper.writerWithDefaultPrettyPrinter().writeValue(file, config);
        } catch (IOException e) {
            log.error("Error writing default config file: {}", e.getMessage());
        }
    }
    
    // endregion

    // region Helpers

    /** @return Config object with default values. */
    private static Config defaultConfig() {
        return new Config(8080, DEFAULT_UPLOAD_FILE_MAX_SIZE_MB, null, 30,
            "/usr/local/bin/yt-dlp", "/usr/local/bin/deno",
            "repository",
            "repository/repositories/links_repositories.json",
            "repository/endpoint_access_tokens.json",
            "repository/uploaded_files_raw/",
            "repository/uploaded_files/uploaded_files.json",
            "repository/short_url/short_url.json",
            "repository/burn_link/burn_link.json",
            "repository/burn_image/burn_image.json",
            "repository/burn_image_raw/",
            "repository/www.youtube.com_cookies.txt"
        );
    }

    private static int resolveUploadFileMaxSizeMb(Integer uploadFileMaxSizeMb, Integer legacyUploadFileMaxSizeBytes) {
        if (uploadFileMaxSizeMb != null) {
            return uploadFileMaxSizeMb;
        }
        if (legacyUploadFileMaxSizeBytes != null) {
            return (int) Math.ceil((double) legacyUploadFileMaxSizeBytes / BYTES_PER_MEGABYTE);
        }
        return DEFAULT_UPLOAD_FILE_MAX_SIZE_MB;
    }

    // endregion
    // endregion

}
