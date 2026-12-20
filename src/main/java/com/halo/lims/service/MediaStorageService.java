package com.halo.lims.service;

import com.halo.lims.model.MediaAsset;
import com.halo.lims.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaStorageService {

    private static final long MAX_FILE_SIZE = 25 * 1024 * 1024;
    private static final List<String> ALLOWED_MIME_TYPES = List.of(
            "image/jpeg", "image/png", "image/webp", "image/gif", "application/pdf"
    );

    private final GcsService gcsService;
    private final MediaAssetRepository mediaAssetRepository;

    @Transactional
    public Map<String, Object> uploadFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Received empty file");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("File size exceeds 25MB limit");
        }

        String rawMimeType = file.getContentType();
        String safeMimeType = (rawMimeType == null || rawMimeType.isBlank())
                ? "application/octet-stream"
                : rawMimeType.toLowerCase(Locale.ROOT);

        if (!ALLOWED_MIME_TYPES.contains(safeMimeType)) {
            throw new IllegalArgumentException("Unsupported file type. Only JPEG, PNG, WEBP, GIF, and PDF are allowed");
        }

        String rawFileName = file.getOriginalFilename();
        String leafName = (rawFileName != null && !rawFileName.isBlank())
                ? Paths.get(rawFileName).getFileName().toString()
                : "upload";
        String sanitizedLeaf = leafName.replaceAll("[^a-zA-Z0-9._-]", "_");
        String safeFileName = UUID.randomUUID().toString().substring(0, 8) + "_" + sanitizedLeaf;

        log.info("Uploading sanitized file: {}, size: {}", safeFileName, file.getSize());

        String folder = "uploads/";
        String url = gcsService.uploadFile(file.getBytes(), safeMimeType, folder, safeFileName);

        boolean inlineStorage = url != null && url.startsWith("data:");
        String safeStoragePath = inlineStorage ? ("inline/" + safeFileName) : (folder + safeFileName);
        String safePublicUrl = inlineStorage ? null : limit(url, 1024);

        MediaAsset asset = MediaAsset.builder()
                .fileName(safeFileName)
                .assetType("STORAGE_UPLOAD")
                .entityType("SYSTEM_UPLOAD")
                .entityId(0)
                .url(url)
                .publicUrl(safePublicUrl)
                .mimeType(safeMimeType)
                .fileSize(file.getSize())
                .fileSizeBytes((int) Math.min(Integer.MAX_VALUE, file.getSize()))
                .storageProvider(inlineStorage ? "INLINE" : "GCS")
                .storagePath(limit(safeStoragePath, 1024))
                .build();

        MediaAsset savedAsset = mediaAssetRepository.save(asset);
        String publicAccessUrl = inlineStorage ? url : (GcsService.PUBLIC_MEDIA_PREFIX + safeStoragePath);
        return Map.of("url", publicAccessUrl, "assetId", savedAsset.getId());
    }

    public record MediaContent(byte[] bytes, String contentType) {}

    public MediaContent getPublicMedia(String folder, String fileName) {
        if (folder == null || !GcsService.ALLOWED_MEDIA_FOLDERS.contains(folder)) {
            throw new IllegalArgumentException("Invalid media folder");
        }
        if (fileName == null || fileName.isBlank()
                || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new IllegalArgumentException("Invalid file name");
        }

        String objectName = folder + "/" + fileName;
        byte[] bytes = gcsService.downloadObject(objectName);
        if (bytes == null || bytes.length == 0) {
            return null;
        }

        String contentType = mediaAssetRepository.findFirstByStoragePathOrderByIdDesc(objectName)
                .map(MediaAsset::getMimeType)
                .filter(mt -> mt != null && !mt.isBlank() && !mt.equalsIgnoreCase("application/octet-stream"))
                .orElseGet(() -> guessContentType(fileName));

        return new MediaContent(bytes, contentType);
    }

    public static String guessContentType(String fileName) {
        if (fileName == null) return "application/octet-stream";
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return "application/octet-stream";
    }

    private static String limit(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
