package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.dto.DiscrepancyTrendDTO;
import com.invenlogic.workshopmis.dto.ReviewRequestDTO;
import com.invenlogic.workshopmis.dto.WarrantyClaimDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.entity.WarrantyClaimChangeLog;
import com.invenlogic.workshopmis.entity.WarrantyClaimSnapshot;
import com.invenlogic.workshopmis.service.WarrantyClaimHistoryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

// Exposes WarrantyClaimChangeLog (populated by WarrantyExcelService on every
// import) - the timeline of every observed claimStatus/claimAmount/
// approvedAmount/settledAmount change per claim, and the subset of those
// changes that look suspicious given the real claim lifecycle (see
// WarrantyClaimHistoryService for the rules).
@RestController
@RequestMapping("/api/warranty-claim-history")
public class WarrantyClaimHistoryController {

    private final WarrantyClaimHistoryService warrantyClaimHistoryService;

    public WarrantyClaimHistoryController(WarrantyClaimHistoryService warrantyClaimHistoryService) {
        this.warrantyClaimHistoryService = warrantyClaimHistoryService;
    }

    // Backs the "Full Change History" screen - every detected change (not
    // just flagged ones), optionally narrowed by a claim-number substring,
    // a date range, and/or a claimStatus value (status - see
    // getStatusOptions() below for where its real, non-hardcoded options come
    // from). All params optional; with none, returns the entire table
    // most-recent-first.
    @GetMapping
    public List<WarrantyClaimChangeLog> searchHistory(
            @RequestParam(required = false) String claimNumber,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status) {
        return warrantyClaimHistoryService.searchHistory(claimNumber, fromDate, toDate, status);
    }

    // Real distinct claimStatus values ever recorded, for the Status filter
    // dropdown on both Claim History tabs - never hardcoded.
    @GetMapping("/status-options")
    public List<String> getStatusOptions() {
        return warrantyClaimHistoryService.getDistinctClaimStatusValues();
    }

    @GetMapping("/by-claim/{claimNumber}")
    public List<WarrantyClaimChangeLog> getHistoryForClaim(@PathVariable String claimNumber) {
        return warrantyClaimHistoryService.getHistoryForClaim(claimNumber);
    }

    @GetMapping("/by-jobcard/{jcNumber}")
    public List<WarrantyClaimChangeLog> getHistoryForJobCard(@PathVariable String jcNumber) {
        return warrantyClaimHistoryService.getHistoryForJobCard(jcNumber);
    }

    // status optional (unset -> the Overview badge's own no-arg call keeps
    // seeing the TRUE total) - same real, non-hardcoded status values as
    // searchHistory()'s own status param. reviewed (2026-08-07) is a second,
    // independent optional filter - see WarrantyClaimHistoryService's own
    // comment on the 2-arg overload.
    @GetMapping("/flagged")
    public List<WarrantyClaimDiscrepancyDTO> getFlaggedDiscrepancies(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean reviewed) {
        return warrantyClaimHistoryService.findFlaggedDiscrepancies(status, reviewed);
    }

    // Powers the "Discrepancy Trend" panel on the Overview/Upload landing
    // page - monthly counts + branch breakdown of flagged discrepancies over
    // a trailing window (default last 6 months; see
    // WarrantyClaimHistoryService.getDiscrepancyTrend()). months is
    // optional/unvalidated here - the service clamps it to a sane range.
    @GetMapping("/trend")
    public DiscrepancyTrendDTO getDiscrepancyTrend(@RequestParam(required = false) Integer months) {
        return warrantyClaimHistoryService.getDiscrepancyTrend(months);
    }

    // ---- Snapshot Viewer (requirement #2, 2026-08-07) ----

    // Batch picker - every past Warranty Claim upload, most recent first.
    @GetMapping("/upload-batches")
    public List<UploadBatch> getUploadBatches() {
        return warrantyClaimHistoryService.getUploadBatches();
    }

    // The full warranty_claim table exactly as it looked right after one
    // specific upload.
    @GetMapping("/snapshot/{batchId}")
    public List<WarrantyClaimSnapshot> getSnapshot(@PathVariable Long batchId) {
        return warrantyClaimHistoryService.getSnapshot(batchId);
    }

    // ---- Review workflow (2026-08-07) ----

    // id is the underlying WarrantyClaimChangeLog row's own id (see
    // WarrantyClaimDiscrepancyDTO.id's own comment) - 404 if it doesn't
    // exist rather than a generic 500, same pattern GlobalExceptionHandler
    // already reserves for JcNumberNotFoundException elsewhere in this app.
    @PutMapping("/flagged/{id}/review")
    public ResponseEntity<WarrantyClaimChangeLog> setReviewed(@PathVariable Long id, @RequestBody ReviewRequestDTO body) {
        WarrantyClaimChangeLog updated = warrantyClaimHistoryService.setReviewed(
                id, body.isReviewed(), body.getReviewedBy(), body.getReviewNote());
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }
}
