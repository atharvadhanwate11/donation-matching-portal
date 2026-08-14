package com.ngo.platform.common;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Shared pagination envelope defined in Phase 0:
 *
 * <pre>{@code
 * { "content": [...], "page": 0, "size": 20, "totalElements": 5, "totalPages": 1 }
 * }</pre>
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(List<T> content, int page, int size, long totalElements) {
        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
        return new PageResponse<>(content, page, size, totalElements, totalPages);
    }

    public static <T> PageResponse<T> from(Page<T> page) {
        return of(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}
