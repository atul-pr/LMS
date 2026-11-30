package com.truedue.lms.common.outbox;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/outbox")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class OutboxAdminController {

    private final OutboxAdminService outboxAdminService;

    @GetMapping("/failed")
    public ResponseEntity<List<OutboxEvent>> listFailed(@RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(outboxAdminService.listFailedEvents(limit));
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<OutboxEvent> retry(@PathVariable Long id) {
        return ResponseEntity.ok(outboxAdminService.retryFailedEvent(id));
    }
}
