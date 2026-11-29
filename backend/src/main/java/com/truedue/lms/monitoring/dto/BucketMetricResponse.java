package com.truedue.lms.monitoring.dto;

import com.truedue.lms.monitoring.domain.OverdueClassification;
import java.math.BigDecimal;

public record BucketMetricResponse(
        OverdueClassification classification,
        long accountCount,
        BigDecimal outstandingAmount
) {
}
