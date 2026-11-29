package com.truedue.lms.monitoring.job;

import com.truedue.lms.monitoring.service.OverdueClassificationService;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Distributed ShedLock-guarded nightly job that triggers DPD and SMA/NPA classification.
 */
@Component
@RequiredArgsConstructor
public class OverdueClassificationJob {

    private final OverdueClassificationService overdueClassificationService;

    @Scheduled(cron = "${truedue.monitoring.classification-cron}")
    @SchedulerLock(
            name = "overdueClassificationJob",
            lockAtMostFor = "${truedue.monitoring.lock-at-most-for}",
            lockAtLeastFor = "${truedue.monitoring.lock-at-least-for}"
    )
    public void runNightlyClassification() {
        LockAssert.assertLocked();
        overdueClassificationService.classifyActiveAccounts();
    }
}
