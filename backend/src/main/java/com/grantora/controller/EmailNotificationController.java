package com.grantora.controller;

import com.grantora.dto.EmailNotificationSummaryResponse;
import com.grantora.service.BeneficiaryEmailService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/email-notifications")
@PreAuthorize("hasRole('ADMIN')")
public class EmailNotificationController {

    private final BeneficiaryEmailService beneficiaryEmailService;

    public EmailNotificationController(BeneficiaryEmailService beneficiaryEmailService) {
        this.beneficiaryEmailService = beneficiaryEmailService;
    }

    @GetMapping
    public ResponseEntity<EmailNotificationSummaryResponse> getSummary() {
        return ResponseEntity.ok(beneficiaryEmailService.getAdminEmailSummary());
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<EmailNotificationSummaryResponse.EmailLogEntryResponse> retryOne(
            @PathVariable Long id) {
        return ResponseEntity.ok(beneficiaryEmailService.retryEmail(id));
    }

    @PostMapping("/retry-failed")
    public ResponseEntity<Map<String, Object>> retryFailed() {
        return ResponseEntity.ok(beneficiaryEmailService.retryAllFailedAndQueued());
    }

    @PostMapping("/test")
    public ResponseEntity<EmailNotificationSummaryResponse.EmailLogEntryResponse> sendTestEmail(
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        String recipient = body != null ? body.get("recipientEmail") : null;
        return ResponseEntity.ok(beneficiaryEmailService.sendAdminTestEmail(
                recipient,
                authentication != null ? authentication.getName() : "admin"));
    }
}
