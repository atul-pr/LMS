package com.truedue.lms.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.entity.AuditLog;
import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.auth.security.AuthPrincipal;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private AuditLogRepository auditLogRepository;

    private AuditService auditService;

    @BeforeEach
    void setUp() {
        auditService = new AuditService(auditLogRepository, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void recordCapturesCurrentUserFromSecurityContextAndSavesDetails() {
        AuthPrincipal principal = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities())
        );

        when(auditLogRepository.save(any(AuditLog.class))).thenAnswer(invocation -> {
            AuditLog log = invocation.getArgument(0);
            ReflectionTestUtils.setField(log, "id", 88L);
            return log;
        });

        AuditLogResponse response = auditService.record(
                "LOAN_APPLICATION",
                55L,
                "SUBMIT",
                "DRAFT",
                "SUBMITTED"
        );

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLog saved = captor.getValue();

        assertThat(saved.getActorUserId()).isEqualTo(201L);
        assertThat(saved.getDetails()).containsEntry("oldValue", "DRAFT");
        assertThat(saved.getDetails()).containsEntry("newValue", "SUBMITTED");

        assertThat(response.id()).isEqualTo(88L);
        assertThat(response.actorUserId()).isEqualTo(201L);
        assertThat(response.entityType()).isEqualTo("LOAN_APPLICATION");
        assertThat(response.entityId()).isEqualTo(55L);
        assertThat(response.action()).isEqualTo("SUBMIT");
        assertThat(response.oldValue()).isEqualTo("DRAFT");
        assertThat(response.newValue()).isEqualTo("SUBMITTED");
        assertThat(response.createdAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listAuditLogsFiltersAndValidatesPagination() {
        AuditLog entry = new AuditLog(
                1L,
                "USER",
                55L,
                "STAFF_USER_CREATED",
                Map.of("newValue", Map.of("email", "kavita@truedue.test")),
                FIXED_NOW
        );
        ReflectionTestUtils.setField(entry, "id", 90L);
        when(auditLogRepository.findAll(
                any(org.springframework.data.jpa.domain.Specification.class),
                any(org.springframework.data.domain.Pageable.class)
        )).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(entry)));

        var page = auditService.listAuditLogs(
                "user",
                "staff_user_created",
                1L,
                org.springframework.data.domain.PageRequest.of(0, 20)
        );

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).action()).isEqualTo("STAFF_USER_CREATED");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> auditService.listAuditLogs(
                null,
                null,
                null,
                org.springframework.data.domain.PageRequest.of(0, 200)
        )).isInstanceOf(com.truedue.lms.common.exception.BadRequestException.class);
    }

    @Test
    void recordUsesRequiredTransactionPropagation() throws NoSuchMethodException {
        Method method = AuditService.class.getMethod(
                "record",
                String.class,
                Long.class,
                String.class,
                Object.class,
                Object.class
        );
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertThat(transactional).isNotNull();
        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRED);
    }

    @Test
    void getHistoryReturnsOldestFirstTimeline() {
        AuditLog first = new AuditLog(101L, "LOAN_APPLICATION", 55L, "SUBMIT",
                Map.of("oldValue", "DRAFT", "newValue", "SUBMITTED"), FIXED_NOW);
        AuditLog second = new AuditLog(201L, "LOAN_APPLICATION", 55L, "START_REVIEW",
                Map.of("oldValue", "SUBMITTED", "newValue", "UNDER_REVIEW"), FIXED_NOW.plusSeconds(60));
        when(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc("LOAN_APPLICATION", 55L))
                .thenReturn(List.of(first, second));

        List<AuditLogResponse> history = auditService.getHistory("LOAN_APPLICATION", 55L);

        assertThat(history).extracting(AuditLogResponse::action)
                .containsExactly("SUBMIT", "START_REVIEW");
        assertThat(history).extracting(AuditLogResponse::createdAt)
                .containsExactly(FIXED_NOW, FIXED_NOW.plusSeconds(60));
    }
}
