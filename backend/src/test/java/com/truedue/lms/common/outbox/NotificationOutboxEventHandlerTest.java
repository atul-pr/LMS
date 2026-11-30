package com.truedue.lms.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class NotificationOutboxEventHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void sendsSmtpEmailsForApprovalDisbursementAndRepaymentEvents() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        NotificationMailProperties props = new NotificationMailProperties(true, "lms@truedue.local", null);
        NotificationOutboxEventHandler handler = new NotificationOutboxEventHandler(
                providerOf(mailSender),
                objectMapper,
                providerOf(props)
        );

        assertThat(handler.supports(NotificationOutboxEventHandler.EVENT_LOAN_APPROVED)).isTrue();
        assertThat(handler.supports(NotificationOutboxEventHandler.EVENT_LOAN_DISBURSED)).isTrue();
        assertThat(handler.supports(NotificationOutboxEventHandler.EVENT_REPAYMENT_RECEIVED)).isTrue();

        handler.handle(event(
                1L,
                NotificationOutboxEventHandler.EVENT_LOAN_APPROVED,
                10L,
                "{\"applicationNumber\":\"APP-0010\",\"requestedAmount\":50000.00,\"customerEmail\":\"borrower@truedue.test\",\"customerName\":\"Asha\"}"
        ));
        handler.handle(event(
                2L,
                NotificationOutboxEventHandler.EVENT_LOAN_DISBURSED,
                20L,
                "{\"accountNumber\":\"LN-0020\",\"principalAmount\":50000.00,\"firstDueDate\":\"2027-01-01\",\"customerEmail\":\"borrower@truedue.test\"}"
        ));
        handler.handle(event(
                3L,
                NotificationOutboxEventHandler.EVENT_REPAYMENT_RECEIVED,
                20L,
                "{\"paymentReference\":\"PAY-001\",\"amount\":4500.00,\"principalComponent\":4000.00,\"interestComponent\":500.00,\"penaltyComponent\":0.00,\"status\":\"ACTIVE\",\"customerEmail\":\"borrower@truedue.test\"}"
        ));

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.times(3)).send(captor.capture());
        List<SimpleMailMessage> sent = captor.getAllValues();

        assertThat(sent.get(0).getSubject()).contains("Loan Approved").contains("APP-0010");
        assertThat(sent.get(0).getTo()).containsExactly("borrower@truedue.test");
        assertThat(sent.get(1).getSubject()).contains("Loan Disbursed").contains("LN-0020");
        assertThat(sent.get(2).getSubject()).contains("Repayment Receipt").contains("PAY-001");
        assertThat(sent.get(2).getText()).contains("4500.00").contains("4000.00");
    }

    @Test
    void skipsSmtpWhenDisabledAndPropagatesMailErrorsWhenEnabled() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        NotificationOutboxEventHandler disabledHandler = new NotificationOutboxEventHandler(
                providerOf(mailSender),
                objectMapper,
                providerOf(new NotificationMailProperties(false, "lms@truedue.local", null))
        );
        OutboxEvent evt = event(
                4L,
                NotificationOutboxEventHandler.EVENT_LOAN_APPROVED,
                11L,
                "{\"applicationNumber\":\"APP-0011\",\"customerEmail\":\"borrower@truedue.test\"}"
        );
        disabledHandler.handle(evt);
        verifyNoInteractions(mailSender);

        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));
        NotificationOutboxEventHandler enabledHandler = new NotificationOutboxEventHandler(
                providerOf(mailSender),
                objectMapper,
                providerOf(new NotificationMailProperties(true, "lms@truedue.local", null))
        );
        assertThatThrownBy(() -> enabledHandler.handle(evt)).isInstanceOf(MailSendException.class);
    }

    private OutboxEvent event(Long id, String type, Long aggregateId, String payload) {
        return new OutboxEvent(
                id,
                type,
                String.valueOf(aggregateId),
                payload,
                OutboxStatus.PENDING,
                0,
                Instant.now(),
                null
        );
    }

    @SuppressWarnings("unchecked")
    private <T> ObjectProvider<T> providerOf(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }
}
