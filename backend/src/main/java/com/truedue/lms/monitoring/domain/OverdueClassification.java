package com.truedue.lms.monitoring.domain;

/**
 * Regulatory asset classification buckets aligned with RBI SMA/NPA days-past-due thresholds.
 */
public enum OverdueClassification {
    STANDARD,
    SMA_0,
    SMA_1,
    SMA_2,
    NPA
}
