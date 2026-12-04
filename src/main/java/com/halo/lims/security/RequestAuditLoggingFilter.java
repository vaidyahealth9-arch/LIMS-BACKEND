package com.halo.lims.security;

import com.halo.lims.audit.RequestMetadataContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class RequestAuditLoggingFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(RequestAuditLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long startTimeMs = System.currentTimeMillis();
        String requestId = request.getHeader("X-Request-Id");
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        String clientIp = extractClientIp(request);
        String userAgent = truncate(request.getHeader("User-Agent"), 255);
        RequestMetadataContext.set(new RequestMetadataContext.Metadata(clientIp, userAgent, truncate(requestId, 64)));

        try {
            filterChain.doFilter(request, response);
        } finally {
            RequestMetadataContext.clear();
            long durationMs = System.currentTimeMillis() - startTimeMs;
            String path = request.getRequestURI();
            String maskedPath = maskPiiInPath(path);
            logger.info("AUDIT request method={} path={} status={} durationMs={}",
                    request.getMethod(),
                    maskedPath,
                    response.getStatus(),
                    durationMs);
        }
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return truncate(forwarded.split(",")[0].trim(), 45);
        }
        return truncate(request.getRemoteAddr(), 45);
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    /**
     * Simple PII masking for production logs.
     * Replaces segments that look like IDs (P-XXXX, INV-XXXX, etc.) with [ID].
     */
    private String maskPiiInPath(String path) {
        if (path == null) return "";
        return path.replaceAll("/(P-|INV-|ENC-|an-|MT-)[a-zA-Z0-9_-]+", "/[ID]")
                   .replaceAll("/\\d+", "/[ID]");
    }
}
