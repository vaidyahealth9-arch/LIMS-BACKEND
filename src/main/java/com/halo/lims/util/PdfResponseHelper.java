package com.halo.lims.util;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Shared HTTP response builder for inline PDF downloads with no-cache headers.
 */
public final class PdfResponseHelper {

    private PdfResponseHelper() {
    }

    public static ResponseEntity<byte[]> inlinePdf(byte[] pdfBytes, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + filename + "\"");
        headers.setCacheControl(CacheControl.noStore().mustRevalidate().cachePrivate());
        headers.setPragma("no-cache");
        headers.setExpires(0);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }
}
