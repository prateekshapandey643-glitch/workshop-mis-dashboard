package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.dto.DiscrepancyTrendDTO;
import com.invenlogic.workshopmis.dto.ReviewRequestDTO;
import com.invenlogic.workshopmis.dto.SpareConsumptionDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import com.invenlogic.workshopmis.entity.SpareConsumptionSnapshot;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.service.SpareConsumptionHistoryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

// Exposes SpareConsumptionChangeLog (populated by SpareConsumptionExcelService
// on every import) - the timeline of every observed invoiceStatus/rate/
// soldQty/value/taxAmountAfterDiscount/cgst/igst/sgst/utgst change per line
// item, and the subset of those changes that look suspicious. Mirrors
// WarrantyClaimHistoryController exactly - see SpareConsumptionHistoryService
// for the rules.
@RestController
@RequestMapping("/api/spare-consumption-history")
public class SpareConsumptionHistoryController {

    private final SpareConsumptionHistoryService spareConsumptionHistoryService;

    public SpareConsumptionHistoryController(SpareConsumptionHistoryService spareConsumptionHistoryService) {
        this.spareConsumptionHistoryService = spareConsumptionHistoryService;
    }

    // Backs the "Full Change History" tab - every detected change (not just
    // flagged ones), optionally narrowed by an Invoice Number substring, a
    // date range, and/or an invoiceStatus value (status). All params
    // optional; with none, returns the entire table most-recent-first.
    @GetMapping
    public List<SpareConsumptionChangeLog> searchHistory(
            @RequestParam(required = false) String invoiceNumber,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status) {
        return spareConsumptionHistoryService.searchHistory(invoiceNumber, fromDate, toDate, status);
    }

    // Real distinct invoiceStatus values ever recorded, for the Status filter
    // dropdown on the Spare Consumption tab - never hardcoded.
    @GetMapping("/status-options")
    public List<String> getStatusOptions() {
        return spareConsumptionHistoryService.getDistinctInvoiceStatusValues();
    }

    // reviewed (2026-08-07) - see WarrantyClaimHistoryController's own
    // comment on the equivalent param.
    @GetMapping("/flagged")
    public List<SpareConsumptionDiscrepancyDTO> getFlaggedDiscrepancies(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean reviewed) {
        return spareConsumptionHistoryService.findFlaggedDiscrepancies(status, reviewed);
    }

    // Mirrors WarrantyClaimHistoryController.getDiscrepancyTrend() exactly -
    // see SpareConsumptionHistoryService.getDiscrepancyTrend() for the logic.
    @GetMapping("/trend")
    public DiscrepancyTrendDTO getDiscrepancyTrend(@RequestParam(required = false) Integer months) {
        return spareConsumptionHistoryService.getDiscrepancyTrend(months);
    }

    // ---- Snapshot Viewer (requirement #2, 2026-08-07) ----
    // Mirrors WarrantyClaimHistoryController's equivalent endpoints exactly.

    @GetMapping("/upload-batches")
    public List<UploadBatch> getUploadBatches() {
        return spareConsumptionHistoryService.getUploadBatches();
    }

    @GetMapping("/snapshot/{batchId}")
    public List<SpareConsumptionSnapshot> getSnapshot(@PathVariable Long batchId) {
        return spareConsumptionHistoryService.getSnapshot(batchId);
    }

    // ---- Review workflow (2026-08-07) ----

    @PutMapping("/flagged/{id}/review")
    public ResponseEntity<SpareConsumptionChangeLog> setReviewed(@PathVariable Long id, @RequestBody ReviewRequestDTO body) {
        SpareConsumptionChangeLog updated = spareConsumptionHistoryService.setReviewed(
                id, body.isReviewed(), body.getReviewedBy(), body.getReviewNote());
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }
}
