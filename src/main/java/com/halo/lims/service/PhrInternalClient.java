package com.halo.lims.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.IdTokenCredentials;
import com.google.auth.oauth2.IdTokenProvider;
import com.halo.lims.dto.patient.PatientRegistrationResponse;
import com.halo.lims.dto.patient.PhrProfileSummaryDto;
import com.halo.lims.model.Patient;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Service
public class PhrInternalClient {

    private static final Logger log = LoggerFactory.getLogger(PhrInternalClient.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String internalAuthMode;
    private final String environment;
    private final String internalSecretKey;
    private final String phrServiceUrl;
    private final String phrServiceUrlCloud;
    private final CircuitBreaker circuitBreaker;

    private final Object tokenLock = new Object();
    private volatile IdTokenCredentials cachedTokenCredentials;
    private volatile String cachedTokenAudience;

    public PhrInternalClient(
            ObjectMapper objectMapper,
            @Qualifier("phrServiceCircuitBreaker") CircuitBreaker circuitBreaker,
            @Value("${app.internal.auth.mode:auto}") String internalAuthMode,
            @Value("${app.environment:development}") String environment,
            @Value("${app.internal.secret-key:}") String internalSecretKey,
            @Value("${app.internal.phr-base-url:http://localhost:8000}") String phrServiceUrl,
            @Value("${app.internal.phr-base-url-cloud:}") String phrServiceUrlCloud
    ) {
        this.objectMapper = objectMapper;
        this.circuitBreaker = circuitBreaker;
        this.internalAuthMode = internalAuthMode;
        this.environment = environment;
        this.internalSecretKey = internalSecretKey;
        this.phrServiceUrl = phrServiceUrl;
        this.phrServiceUrlCloud = phrServiceUrlCloud;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public java.util.Optional<PatientRegistrationResponse> fetchPatientProfileByMobile(String mobile, String relationship) {
        String normalizedMobile = Patient.normalizePhone(mobile);
        if (normalizedMobile == null) {
            return java.util.Optional.empty();
        }

        if (!circuitBreaker.tryAcquirePermission()) {
            log.warn("PHR internal client circuit open; skipping lookup for mobile={}", maskMobile(normalizedMobile));
            return java.util.Optional.empty();
        }

        String encodedMobile = URLEncoder.encode(normalizedMobile, StandardCharsets.UTF_8);
        String url = resolveBaseUrl() + "/api/v1/auth/users/by-phone/" + encodedMobile;
        if (relationship != null && !relationship.isBlank()) {
            url += "?relationship=" + URLEncoder.encode(relationship.toLowerCase(), StandardCharsets.UTF_8);
        }

        long callStartNanos = System.nanoTime();
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                log.info("Calling PHR lookup attempt={} mobile={}", attempt + 1, maskMobile(normalizedMobile));
                HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Accept", "application/json")
                        .header("X-User-Mobile", normalizedMobile)
                        .GET();

                if (isOidcAuthEnabled()) {
                    requestBuilder.header("Authorization", "Bearer " + fetchIdToken(resolveBaseUrl()));
                } else {
                    if (internalSecretKey == null || internalSecretKey.isBlank()) {
                        throw new IllegalStateException("INTERNAL_SECRET_KEY is required for local internal auth");
                    }
                    requestBuilder.header("X-Internal-Secret", internalSecretKey);
                }

                HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                log.info("PHR lookup response status={} mobile={}", status, maskMobile(normalizedMobile));

                if (status == HttpStatus.OK.value()) {
                    markSuccess(callStartNanos);
                    PatientRegistrationResponse mapped = mapPatientRegistrationResponse(response.body());
                    log.info("PHR lookup mapped successfully mobile={} id={}", maskMobile(normalizedMobile), mapped.getId());
                    return java.util.Optional.of(mapped);
                }

                if (status == HttpStatus.NOT_FOUND.value()) {
                    markSuccess(callStartNanos);
                    return java.util.Optional.empty();
                }

                if (isRetryableStatus(status) && attempt < 2) {
                    sleepBackoff(attempt);
                    continue;
                }

                markFailure(callStartNanos, new IllegalStateException("PHR lookup HTTP " + status));
                log.warn("PHR lookup failed with status {} for mobile={}", status, maskMobile(normalizedMobile));
                return java.util.Optional.empty();
            } catch (Exception ex) {
                if (attempt < 2) {
                    log.warn("PHR lookup attempt {} failed for mobile={}: {}", attempt + 1, maskMobile(normalizedMobile), ex.toString());
                    sleepBackoff(attempt);
                    continue;
                }
                markFailure(callStartNanos, ex);
                log.warn("PHR lookup failed for mobile={}: {}", maskMobile(normalizedMobile), ex.toString());
                return java.util.Optional.empty();
            }
        }

        circuitBreaker.releasePermission();
        return java.util.Optional.empty();
    }

    public java.util.Optional<PatientRegistrationResponse> fetchPatientProfileByAccessCode(String code, String mobile) {
        if (code == null || code.isBlank() || mobile == null || mobile.isBlank()) {
            return java.util.Optional.empty();
        }

        if (!circuitBreaker.tryAcquirePermission()) {
            log.warn("PHR internal client circuit open; skipping lookup for access code");
            return java.util.Optional.empty();
        }

        String normalizedMobile = Patient.normalizePhone(mobile);
        String headerMobile = normalizedMobile != null ? normalizedMobile : mobile.trim();
        String encodedCode = URLEncoder.encode(code.trim().toUpperCase(), StandardCharsets.UTF_8);
        String encodedMobile = URLEncoder.encode(headerMobile, StandardCharsets.UTF_8);
        String url = resolveBaseUrl() + "/api/v1/auth/users/by-access-code/" + encodedCode + "?mobile=" + encodedMobile;

        long callStartNanos = System.nanoTime();
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                log.info("Calling PHR lookup by access code attempt={} mobile={}", attempt + 1, maskMobile(headerMobile));
                HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Accept", "application/json")
                        .header("X-User-Mobile", headerMobile)
                        .GET();

                if (isOidcAuthEnabled()) {
                    requestBuilder.header("Authorization", "Bearer " + fetchIdToken(resolveBaseUrl()));
                } else {
                    if (internalSecretKey == null || internalSecretKey.isBlank()) {
                        throw new IllegalStateException("INTERNAL_SECRET_KEY is required for local internal auth");
                    }
                    requestBuilder.header("X-Internal-Secret", internalSecretKey);
                }

                HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                log.info("PHR lookup by access code response status={} mobile={}", status, maskMobile(headerMobile));

                if (status == HttpStatus.OK.value()) {
                    markSuccess(callStartNanos);
                    PatientRegistrationResponse mapped = mapPatientRegistrationResponse(response.body());
                    log.info("PHR lookup by access code mapped successfully mobile={} id={}", maskMobile(headerMobile), mapped.getId());
                    return java.util.Optional.of(mapped);
                }

                if (status == HttpStatus.NOT_FOUND.value()) {
                    markSuccess(callStartNanos);
                    return java.util.Optional.empty();
                }

                if (isRetryableStatus(status) && attempt < 2) {
                    sleepBackoff(attempt);
                    continue;
                }

                markFailure(callStartNanos, new IllegalStateException("PHR access-code lookup HTTP " + status));
                log.warn("PHR lookup by access code failed with status {} mobile={}", status, maskMobile(headerMobile));
                return java.util.Optional.empty();
            } catch (Exception ex) {
                if (attempt < 2) {
                    log.warn("PHR lookup by access code attempt {} failed mobile={}: {}", attempt + 1, maskMobile(headerMobile), ex.toString());
                    sleepBackoff(attempt);
                    continue;
                }
                markFailure(callStartNanos, ex);
                log.warn("PHR lookup by access code failed mobile={}: {}", maskMobile(headerMobile), ex.toString());
                return java.util.Optional.empty();
            }
        }

        circuitBreaker.releasePermission();
        return java.util.Optional.empty();
    }

    private PatientRegistrationResponse mapPatientRegistrationResponse(String body) throws Exception {
        JsonNode root = objectMapper.readTree(body);
        PatientRegistrationResponse response = new PatientRegistrationResponse();
        response.setId(readInt(root, "id"));
        response.setFirstName(readText(root, "first_name", "firstName"));
        response.setLastName(readText(root, "last_name", "lastName"));
        response.setGender(readText(root, "gender"));
        response.setDateOfBirth(readDate(root, "date_of_birth", "dateOfBirth"));
        response.setContactPhone(readText(root, "contact_phone", "contactPhone"));
        response.setContactEmail(readText(root, "contact_email", "contactEmail"));
        response.setAddressLine1(readText(root, "address_line1", "addressLine1"));
        response.setCity(readText(root, "city"));
        response.setState(readText(root, "state"));
        response.setPostalCode(readText(root, "postal_code", "postalCode"));
        response.setProfiles(readProfiles(root.get("profiles")));
        return response;
    }

    private List<PhrProfileSummaryDto> readProfiles(JsonNode profilesNode) {
        if (profilesNode == null || !profilesNode.isArray()) {
            return null;
        }
        List<PhrProfileSummaryDto> profiles = new ArrayList<>();
        for (JsonNode item : profilesNode) {
            if (item == null || !item.isObject()) {
                continue;
            }
            PhrProfileSummaryDto dto = new PhrProfileSummaryDto();
            dto.setId(readText(item, "id"));
            dto.setFullName(readText(item, "full_name", "fullName"));
            dto.setRelationship(readText(item, "relationship"));
            JsonNode isPrimaryNode = item.get("is_primary");
            if (isPrimaryNode == null) {
                isPrimaryNode = item.get("isPrimary");
            }
            dto.setIsPrimary(isPrimaryNode != null && isPrimaryNode.isBoolean() && isPrimaryNode.booleanValue());
            dto.setDateOfBirth(readDate(item, "date_of_birth", "dateOfBirth"));
            dto.setGender(readText(item, "gender"));
            dto.setBloodGroup(readText(item, "blood_group", "bloodGroup"));
            profiles.add(dto);
        }
        return profiles;
    }

    private Integer readInt(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        return node != null && node.isNumber() ? node.intValue() : null;
    }

    private String readText(JsonNode root, String... fieldNames) {
        for (String fieldName : fieldNames) {
            JsonNode node = root.get(fieldName);
            if (node != null && !node.isNull()) {
                String value = node.asText();
                if (!value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    private LocalDate readDate(JsonNode root, String... fieldNames) {
        String value = readText(root, fieldNames);
        if (value == null) {
            return null;
        }

        try {
            return LocalDate.parse(value.length() >= 10 ? value.substring(0, 10) : value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String resolveBaseUrl() {
        if (isOidcAuthEnabled() && phrServiceUrlCloud != null && !phrServiceUrlCloud.isBlank()) {
            return trimTrailingSlash(phrServiceUrlCloud);
        }
        return trimTrailingSlash(phrServiceUrl);
    }

    private boolean isOidcAuthEnabled() {
        String mode = internalAuthMode == null ? "auto" : internalAuthMode.trim().toLowerCase();
        String env = environment == null ? "development" : environment.trim().toLowerCase();

        if ("oidc".equals(mode)) {
            return true;
        }
        if ("local".equals(mode)) {
            return false;
        }
        return "prod".equals(env) || "production".equals(env);
    }

    private String fetchIdToken(String audience) throws Exception {
        IdTokenCredentials credentials = cachedTokenCredentials;
        if (credentials == null || !audience.equals(cachedTokenAudience)) {
            synchronized (tokenLock) {
                credentials = cachedTokenCredentials;
                if (credentials == null || !audience.equals(cachedTokenAudience)) {
                    GoogleCredentials adc = GoogleCredentials.getApplicationDefault();
                    if (!(adc instanceof IdTokenProvider idTokenProvider)) {
                        throw new IllegalStateException("Runtime credentials do not support ID tokens");
                    }
                    credentials = IdTokenCredentials.newBuilder()
                            .setIdTokenProvider(idTokenProvider)
                            .setTargetAudience(audience)
                            .build();
                    cachedTokenCredentials = credentials;
                    cachedTokenAudience = audience;
                }
            }
        }

        synchronized (tokenLock) {
            var accessToken = credentials.getAccessToken();
            boolean needsRefresh = accessToken == null
                    || accessToken.getExpirationTime() == null
                    || accessToken.getExpirationTime().toInstant().isBefore(Instant.now().plusSeconds(60));
            if (needsRefresh) {
                credentials.refresh();
                accessToken = credentials.getAccessToken();
            }
            return accessToken.getTokenValue();
        }
    }

    private boolean isRetryableStatus(int status) {
        return status == 408 || status == 429 || status >= 500;
    }

    private void sleepBackoff(int attempt) {
        long delayMs = (long) (300 * Math.pow(2, attempt)) + ThreadLocalRandom.current().nextLong(150);
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void markSuccess(long callStartNanos) {
        circuitBreaker.onSuccess(System.nanoTime() - callStartNanos, TimeUnit.NANOSECONDS);
    }

    private void markFailure(long callStartNanos, Throwable error) {
        circuitBreaker.onError(System.nanoTime() - callStartNanos, TimeUnit.NANOSECONDS, error);
    }

    private String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String maskMobile(String mobile) {
        if (mobile == null || mobile.length() <= 4) {
            return "****";
        }
        return "***" + mobile.substring(mobile.length() - 4);
    }
}
