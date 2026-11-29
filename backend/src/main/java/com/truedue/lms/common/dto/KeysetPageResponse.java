package com.truedue.lms.common.dto;

import java.util.List;

public record KeysetPageResponse<T>(
        List<T> content,
        String nextCursor,
        boolean hasNext,
        int size
) {
}
