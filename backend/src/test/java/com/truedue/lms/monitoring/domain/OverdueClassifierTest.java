package com.truedue.lms.monitoring.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OverdueClassifierTest {

    @ParameterizedTest
    @CsvSource({
            "0, STANDARD",
            "1, SMA_0",
            "30, SMA_0",
            "31, SMA_1",
            "60, SMA_1",
            "61, SMA_2",
            "90, SMA_2",
            "91, NPA"
    })
    void classifiesExactRbiDpdBoundaries(int daysPastDue, OverdueClassification expected) {
        assertThat(OverdueClassifier.classify(daysPastDue)).isEqualTo(expected);
    }

    @Test
    void rejectsNegativeDaysPastDue() {
        assertThatThrownBy(() -> OverdueClassifier.classify(-1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negative");
    }
}
