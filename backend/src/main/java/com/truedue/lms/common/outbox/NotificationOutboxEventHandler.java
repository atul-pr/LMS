package com.truedue.lms.common.outbox;

import com.truedue.lms.common.logging.LogMasker;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Logs outbound customer/portfolio notification events published from the transactional outbox.
 */
@Component
@Slf4j
public class NotificationOutboxEventHandler implements OutboxEventHandler {

    public static final String EVENT_LOAN_APPROVED = "LOAN_APPROVED";
    public static final String EVENT_REPAYMENT_RECEIVED = "REPAYMENT_RECEIVED";
    public static final String EVENT_ACCOUNT_CLASSIFIED_NPA = "ACCOUNT_CLASSIFIED_NPA";

    private static final Set<String> SUPPORTED_TYPES = Set.of(
            EVENT_LOAN_APPROVED,
            EVENT_REPAYMENT_RECEIVED,
            EVENT_ACCOUNT_CLASSIFIED_NPA
    );

    @Override
    public boolean supports(String eventType) {
        return SUPPORTED_TYPES.contains(eventType);
    }

    @Override
    public void handle(OutboxEvent event) {
        log.info(
                "Notification dispatched for outbox event: id={}, type={}, aggregateId={}, payload={}",
                event.id(),
                event.eventType(),
                event.aggregateId(),
                LogMasker.mask(event.payload())
        );
    }
}
