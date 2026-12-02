package com.halo.lims.controller;

import com.halo.lims.repository.MediaAssetRepository;
import com.halo.lims.model.MediaAsset;
import com.halo.lims.service.GcsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/storage")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'DOCTOR', 'TECHNICIAN', 'RECEPTIONIST')")
public class StorageController {

    private static final long MAX_FILE_SIZE = 25 * 1024 * 1024; // 25 MB
    private static final List<String> ALLOWED_MIME_TYPES = List.of(
            "image/jpeg", "image/png", "image/webp", "image/gif", "application/pdf"
    );

    private final GcsService gcsService;
    private final MediaAssetRepository mediaAssetRepository;

    private static String limit(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadFile(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Received empty file"));
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            return ResponseEntity.badRequest().body(Map.of("error", "File size exceeds 25MB limit"));
        }

        String rawMimeType = file.getContentType();
        String safeMimeType = (rawMimeType == null || rawMimeType.isBlank())
                ? "application/octet-stream"
                : rawMimeType.toLowerCase(Locale.ROOT);

        if (!ALLOWED_MIME_TYPES.contains(safeMimeType)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unsupported file type. Only JPEG, PNG, WEBP, GIF, and PDF are allowed"));
        }

        try {
            // Sanitize filename: extract leaf filename and strip path traversal characters
            String rawFileName = file.getOriginalFilename();
            String leafName = (rawFileName != null && !rawFileName.isBlank())
                    ? Paths.get(rawFileName).getFileName().toString()
                    : "upload";
            String sanitizedLeaf = leafName.replaceAll("[^a-zA-Z0-9._-]", "_");
            String safeFileName = UUID.randomUUID().toString().substring(0, 8) + "_" + sanitizedLeaf;

            log.info("Received upload request for sanitized file: {}, size: {}", safeFileName, file.getSize());

            String folder = "uploads/";

            String url = gcsService.uploadFile(
                    file.getBytes(),
                    safeMimeType,
                    folder,
                    safeFileName
            );

            boolean inlineStorage = url != null && url.startsWith("data:");
            String safeStoragePath = inlineStorage ? ("inline/" + safeFileName) : (folder + safeFileName);
            String safePublicUrl = inlineStorage ? null : limit(url, 1024);

            // Record metadata in MediaAsset table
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

            return ResponseEntity.ok(Map.of(
                    "url", url,
                    "assetId", savedAsset.getId()
            ));
        } catch (IOException e) {
            log.error("Failed to read file bytes", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to process file"));
        } catch (Exception e) {
            log.error("File upload failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Upload failed: " + e.getMessage()));
        }
    }
}
