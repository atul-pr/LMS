package com.truedue.lms.auth.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Paginated directory payload carrying global status totals across the active search/role/scope filter.
 */
public record AdminUserDirectoryResponse(
        List<AdminUserResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        long activeCount,
        long lockedCount,
        long disabledCount
) {

    public static AdminUserDirectoryResponse of(
            Page<AdminUserResponse> page,
            long activeCount,
            long lockedCount,
            long disabledCount
    ) {
        return new AdminUserDirectoryResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast(),
                activeCount,
                lockedCount,
                disabledCount
        );
    }
}
