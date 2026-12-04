package com.halo.lims.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Map;

/**
 * Shared Pageable construction helper with safe sort-field mapping.
 */
public final class PaginationUtils {

    private PaginationUtils() {
    }

    public static Pageable buildPageable(
            int page,
            int size,
            String sortBy,
            String sortDir,
            Map<String, String> allowedSortFields,
            String defaultSortField
    ) {
        String normalizedSortBy = sortBy != null ? sortBy.trim().toLowerCase() : "";
        String mappedField = allowedSortFields.getOrDefault(normalizedSortBy, defaultSortField);
        Sort.Direction direction = "ASC".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(Math.max(0, page), Math.max(1, size), Sort.by(direction, mappedField));
    }
}
