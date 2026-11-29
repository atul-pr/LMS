package com.truedue.lms.monitoring.domain;

/**
 * Pure domain classifier mapping Days Past Due (DPD) to RBI SMA/NPA asset categories.
 */
public final class OverdueClassifier {

    private OverdueClassifier() {
    }

    /**
     * Classifies an active account strictly from non-negative days past due:
     * 0 -> STANDARD, 1-30 -> SMA_0, 31-60 -> SMA_1, 61-90 -> SMA_2, >90 -> NPA.
     */
    public static OverdueClassification classify(int daysPastDue) {
        if (daysPastDue < 0) {
            throw new IllegalArgumentException("daysPastDue must not be negative: " + daysPastDue);
        }
        if (daysPastDue == 0) {
            return OverdueClassification.STANDARD;
        }
        if (daysPastDue <= 30) {
            return OverdueClassification.SMA_0;
        }
        if (daysPastDue <= 60) {
            return OverdueClassification.SMA_1;
        }
        if (daysPastDue <= 90) {
            return OverdueClassification.SMA_2;
        }
        return OverdueClassification.NPA;
    }
}
