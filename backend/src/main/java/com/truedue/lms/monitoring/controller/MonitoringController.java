package com.truedue.lms.monitoring.controller;

import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.monitoring.dto.BucketMetricResponse;
import com.truedue.lms.monitoring.dto.MonitoringSummaryResponse;
import com.truedue.lms.monitoring.dto.RiskyAccountResponse;
import com.truedue.lms.monitoring.service.MonitoringQueryService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes portfolio monitoring summary, classification bucket breakdown, and top risky accounts.
 */
@RestController
@RequestMapping("/api/monitoring")
@PreAuthorize("hasAnyRole('ADMIN', 'LOAN_OFFICER', 'APPROVER')")
@RequiredArgsConstructor
public class MonitoringController {

    private final MonitoringQueryService monitoringQueryService;

    @GetMapping("/summary")
    public ResponseEntity<MonitoringSummaryResponse> getSummary() {
        return ResponseEntity.ok(monitoringQueryService.getSummary());
    }

    @GetMapping("/buckets")
    public ResponseEntity<List<BucketMetricResponse>> getBuckets() {
        return ResponseEntity.ok(monitoringQueryService.getBuckets());
    }

    @GetMapping("/risky-accounts")
    public ResponseEntity<PagedResponse<RiskyAccountResponse>> getRiskyAccounts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "1") int minDpd
    ) {
        return ResponseEntity.ok(monitoringQueryService.getRiskyAccounts(page, size, minDpd));
    }
}
