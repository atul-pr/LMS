package com.truedue.lms.common.outbox;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.truedue.lms.common.logging.LogMasker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Dispatches transactional outbox notification events via SMTP email (Mailpit/SMTP) when enabled,
 * while always recording masked structured audit logs.
 */
@Component
@Slf4j
public class NotificationOutboxEventHandler implements OutboxEventHandler {

    public static final String EVENT_LOAN_APPROVED = "LOAN_APPROVED";
    public static final String EVENT_LOAN_DISBURSED = "LOAN_DISBURSED";
    public static final String EVENT_REPAYMENT_RECEIVED = "REPAYMENT_RECEIVED";
    public static final String EVENT_ACCOUNT_CLASSIFIED_NPA = "ACCOUNT_CLASSIFIED_NPA";

    private static final Set<String> SUPPORTED_TYPES = Set.of(
            EVENT_LOAN_APPROVED,
            EVENT_LOAN_DISBURSED,
            EVENT_REPAYMENT_RECEIVED,
            EVENT_ACCOUNT_CLASSIFIED_NPA
    );

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final JavaMailSender mailSender;
    private final ObjectMapper objectMapper;
    private final NotificationMailProperties mailProperties;

    public NotificationOutboxEventHandler() {
        this.mailSender = null;
        this.objectMapper = new ObjectMapper();
        this.mailProperties = NotificationMailProperties.disabledDefaults();
    }

    @Autowired
    public NotificationOutboxEventHandler(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectMapper objectMapper,
            ObjectProvider<NotificationMailProperties> mailPropertiesProvider
    ) {
        this.mailSender = mailSenderProvider.getIfAvailable();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        NotificationMailProperties resolved = mailPropertiesProvider.getIfAvailable();
        this.mailProperties = resolved != null ? resolved : NotificationMailProperties.disabledDefaults();
    }

    @Override
    public boolean supports(String eventType) {
        return SUPPORTED_TYPES.contains(eventType);
    }

    @Override
    public void handle(OutboxEvent event) {
        Map<String, Object> payload = parsePayload(event.payload());
        if (mailProperties.emailEnabled() && mailSender != null) {
            String recipient = resolveRecipient(payload);
            if (recipient != null) {
                EmailContent email = buildEmail(event.eventType(), event.aggregateId(), payload);
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(mailProperties.fromAddress());
                message.setTo(recipient);
                message.setSubject(email.subject());
                message.setText(email.body());
                mailSender.send(message);
                log.info(
                        "SMTP notification sent for outbox event: id={}, type={}, aggregateId={}, recipient={}",
                        event.id(),
                        event.eventType(),
                        event.aggregateId(),
                        LogMasker.mask(recipient)
                );
                return;
            }
        }

        log.info(
                "Notification dispatched for outbox event: id={}, type={}, aggregateId={}, payload={}",
                event.id(),
                event.eventType(),
                event.aggregateId(),
                LogMasker.mask(event.payload())
        );
    }

    private Map<String, Object> parsePayload(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(rawPayload, MAP_TYPE);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String resolveRecipient(Map<String, Object> payload) {
        String email = stringVal(payload, "customerEmail");
        if (email != null) {
            return email;
        }
        return mailProperties.fallbackToAddress();
    }

    private EmailContent buildEmail(String eventType, String aggregateId, Map<String, Object> payload) {
        String customerName = stringVal(payload, "customerName");
        String greeting = customerName != null ? "Dear " + customerName + "," : "Hello,";

        return switch (eventType) {
            case EVENT_LOAN_APPROVED -> {
                String appNumber = stringOrDefault(payload, "applicationNumber", "#" + aggregateId);
                String amount = moneyOrDefault(payload, "requestedAmount", "-");
                yield new EmailContent(
                        "TrueDue Loan Approved - Application " + appNumber,
                        "%s%n%nYour loan application (%s) has been approved for amount %s.%n"
                                .formatted(greeting, appNumber, amount)
                                + "Your sanction letter is ready to download in TrueDue LMS."
                );
            }
            case EVENT_LOAN_DISBURSED -> {
                String accountNumber = stringOrDefault(payload, "accountNumber", "#" + aggregateId);
                String principal = moneyOrDefault(payload, "principalAmount", "-");
                String firstDue = stringOrDefault(payload, "firstDueDate", "-");
                yield new EmailContent(
                        "TrueDue Loan Disbursed - Account " + accountNumber,
                        "%s%n%nYour loan account %s has been disbursed.%nPrincipal: %s%nFirst EMI Due Date: %s%n"
                                .formatted(greeting, accountNumber, principal, firstDue)
                );
            }
            case EVENT_REPAYMENT_RECEIVED -> {
                String ref = stringOrDefault(payload, "paymentReference", "#" + aggregateId);
                String total = moneyOrDefault(payload, "amount", "-");
                String principal = moneyOrDefault(payload, "principalComponent", "0.00");
                String interest = moneyOrDefault(payload, "interestComponent", "0.00");
                String penalty = moneyOrDefault(payload, "penaltyComponent", "0.00");
                String status = stringOrDefault(payload, "status", "ACTIVE");
                yield new EmailContent(
                        "TrueDue Repayment Receipt - " + ref,
                        "%s%n%nWe received your payment of %s (Reference: %s).%nBreakdown - Principal: %s, Interest: %s, Penalty: %s%nAccount Status: %s%n"
                                .formatted(greeting, total, ref, principal, interest, penalty, status)
                );
            }
            case EVENT_ACCOUNT_CLASSIFIED_NPA -> new EmailContent(
                    "TrueDue Portfolio Alert - Loan Account #" + aggregateId + " NPA",
                    "Loan account #" + aggregateId + " has transitioned to NPA delinquency classification."
            );
            default -> new EmailContent(
                    "TrueDue Notification - " + eventType,
                    "Notification recorded for aggregate #" + aggregateId + "."
            );
        };
    }

    private String stringOrDefault(Map<String, Object> payload, String key, String fallback) {
        String val = stringVal(payload, key);
        return val != null ? val : fallback;
    }

    private String moneyOrDefault(Map<String, Object> payload, String key, String fallback) {
        Object value = payload.get(key);
        if (value == null) {
            return fallback;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim())
                    .setScale(2, RoundingMode.HALF_UP)
                    .toPlainString();
        } catch (NumberFormatException ex) {
            return stringOrDefault(payload, key, fallback);
        }
    }

    private String stringVal(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value == null) {
            return null;
        }
        String str = String.valueOf(value).trim();
        return str.isEmpty() ? null : str;
    }

    private record EmailContent(String subject, String body) {
    }
}
