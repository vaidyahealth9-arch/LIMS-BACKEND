package com.halo.lims.controller;

import com.halo.lims.service.MediaStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@RestController
@RequestMapping("/api/storage")
@RequiredArgsConstructor
public class StorageController {

    private final MediaStorageService mediaStorageService;

    @PostMapping("/upload")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'DOCTOR', 'PATHOLOGIST', 'TECHNICIAN', 'RECEPTIONIST')")
    public ResponseEntity<Map<String, Object>> uploadFile(@RequestParam("file") MultipartFile file) {
        try {
            return ResponseEntity.ok(mediaStorageService.uploadFile(file));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IOException e) {
            log.error("Failed to read file bytes", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to process file"));
        } catch (Exception e) {
            log.error("File upload failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Upload failed: " + e.getMessage()));
        }
    }

    @GetMapping("/media/{folder}/{fileName:.+}")
    public ResponseEntity<byte[]> getPublicMedia(@PathVariable String folder, @PathVariable String fileName) {
        try {
            MediaStorageService.MediaContent content = mediaStorageService.getPublicMedia(folder, fileName);
            if (content == null) {
                return ResponseEntity.notFound().build();
            }
            MediaType mediaType;
            try {
                mediaType = MediaType.parseMediaType(content.contentType());
            } catch (Exception e) {
                mediaType = MediaType.APPLICATION_OCTET_STREAM;
            }
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
                    .header("X-Content-Type-Options", "nosniff")
                    .body(content.bytes());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            log.error("Failed to fetch media {}/{}", folder, fileName, e);
            return ResponseEntity.internalServerError().build();
        }
    }
}
