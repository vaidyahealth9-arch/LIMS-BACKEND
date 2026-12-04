package com.halo.lims.audit;

/**
 * ThreadLocal holder for HTTP request metadata (client IP, User-Agent, correlation ID)
 * populated by RequestAuditLoggingFilter so ActivityAuditService can enrich audit events.
 */
public final class RequestMetadataContext {

    public record Metadata(String ipAddress, String userAgent, String requestId) {}

    private static final ThreadLocal<Metadata> HOLDER = new ThreadLocal<>();

    private RequestMetadataContext() {}

    public static void set(Metadata metadata) {
        HOLDER.set(metadata);
    }

    public static Metadata get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
