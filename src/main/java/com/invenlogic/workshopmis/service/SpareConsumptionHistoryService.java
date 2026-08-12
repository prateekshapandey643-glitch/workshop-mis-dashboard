package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.DiscrepancyTrendDTO;
import com.invenlogic.workshopmis.dto.SpareConsumptionDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import com.invenlogic.workshopmis.entity.SpareConsumptionSnapshot;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.repository.SpareConsumptionChangeLogRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionSnapshotRepository;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import com.invenlogic.workshopmis.util.DiscrepancyTrendUtil;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

// Reads SpareConsumptionChangeLog (populated by SpareConsumptionExcelService
// on every import) to answer two things: the raw change timeline for one
// line item, and which changes across ALL line items look suspicious.
// Mirrors WarrantyClaimHistoryService's shape/behaviour exactly - see that
// class for the pattern this was built from.
@Service
public class SpareConsumptionHistoryService {

    private static final String ENTITY_TYPE = "SPARE_CONSUMPTION"; // see UploadBatch.entityType's own comment

    private final SpareConsumptionChangeLogRepository spareConsumptionChangeLogRepository;
    private final UploadBatchRepository uploadBatchRepository;
    private final SpareConsumptionSnapshotRepository spareConsumptionSnapshotRepository;

    public SpareConsumptionHistoryService(SpareConsumptionChangeLogRepository spareConsumptionChangeLogRepository,
                                           UploadBatchRepository uploadBatchRepository,
                                           SpareConsumptionSnapshotRepository spareConsumptionSnapshotRepository) {
        this.spareConsumptionChangeLogRepository = spareConsumptionChangeLogRepository;
        this.uploadBatchRepository = uploadBatchRepository;
        this.spareConsumptionSnapshotRepository = spareConsumptionSnapshotRepository;
    }

    // Best-effort default lifecycle, NOT confirmed with business the way
    // WarrantyClaimHistoryService's CLAIM_STATUS_RANK was (2026-08-05) -
    // as of this writing, every real spare_consumption row in production has
    // a blank invoiceStatus (the source exports seen so far never populate
    // that column), so there is no real data to derive this from yet. Built
    // directly from this feature's own spec instead: "Invoice Status moving
    // backward (e.g. from a completed/approved-type status back to Created
    // or Cancelled)" - Cancelled is deliberately given the SAME rank as
    // Created (both read as a "reset", per that example) rather than being
    // treated as an always-legitimate terminal exit the way Warranty's
    // Rejected/Declined/Cancelled are. Revisit once real Invoice Status
    // values are actually observed in an upload.
    private static final Map<String, Integer> INVOICE_STATUS_RANK = Map.ofEntries(
            Map.entry("created", 0),
            Map.entry("cancelled", 0),
            Map.entry("pending", 1),
            Map.entry("generated", 1),
            Map.entry("in process", 1),
            Map.entry("processing", 1),
            Map.entry("approved", 2),
            Map.entry("invoiced", 3),
            Map.entry("completed", 3),
            Map.entry("closed", 3)
    );

    private static final String FIELD_INVOICE_STATUS = "invoiceStatus";
    private static final String FIELD_RATE = "rate";
    private static final String FIELD_SOLD_QTY = "soldQty";
    private static final String FIELD_VALUE = "value";

    // Discrepancy Trend panel defaults - see getDiscrepancyTrend() below.
    private static final int DEFAULT_TREND_MONTHS = 6;
    private static final int MAX_TREND_MONTHS = 24;

    public List<SpareConsumptionChangeLog> getHistoryForInvoice(String invoiceNumber) {
        return spareConsumptionChangeLogRepository.findByInvoiceNumberContainingIgnoreCaseOrderByChangedAtDesc(invoiceNumber);
    }

    // Powers the "Full Change History" tab - every detected change (not just
    // flagged ones), optionally narrowed to an Invoice Number substring
    // and/or a date range and/or an invoiceStatus value. Dispatches to one of
    // 4 derived-query methods rather than a single nullable-parameter @Query -
    // see SpareConsumptionChangeLogRepository's own comment for why.
    public List<SpareConsumptionChangeLog> searchHistory(String invoiceNumber, LocalDate fromDate, LocalDate toDate, String status) {
        String trimmed = (invoiceNumber == null || invoiceNumber.isBlank()) ? null : invoiceNumber.trim();
        boolean hasDateFilter = fromDate != null || toDate != null;
        LocalDateTime from = (fromDate == null) ? LocalDateTime.of(1900, 1, 1, 0, 0) : fromDate.atStartOfDay();
        LocalDateTime to = (toDate == null) ? LocalDateTime.of(9999, 12, 31, 23, 59, 59) : toDate.atTime(23, 59, 59, 999_999_999);

        List<SpareConsumptionChangeLog> results;
        if (trimmed != null && hasDateFilter) {
            results = spareConsumptionChangeLogRepository.findByInvoiceNumberContainingIgnoreCaseAndChangedAtBetweenOrderByChangedAtDesc(trimmed, from, to);
        } else if (trimmed != null) {
            results = spareConsumptionChangeLogRepository.findByInvoiceNumberContainingIgnoreCaseOrderByChangedAtDesc(trimmed);
        } else if (hasDateFilter) {
            results = spareConsumptionChangeLogRepository.findByChangedAtBetweenOrderByChangedAtDesc(from, to);
        } else {
            results = spareConsumptionChangeLogRepository.findAllByOrderByChangedAtDesc();
        }

        return filterByInvoiceStatus(results, status);
    }

    private List<SpareConsumptionChangeLog> filterByInvoiceStatus(List<SpareConsumptionChangeLog> rows, String status) {
        if (status == null || status.isBlank()) return rows;
        String trimmed = status.trim();
        return rows.stream()
                .filter(e -> FIELD_INVOICE_STATUS.equals(e.getFieldName())
                        && (trimmed.equalsIgnoreCase(e.getOldValue()) || trimmed.equalsIgnoreCase(e.getNewValue())))
                .collect(Collectors.toList());
    }

    // Real distinct invoiceStatus values ever recorded in the change log
    // (union of oldValue and newValue) - pulled from the real data, not
    // hardcoded, same as WarrantyClaimHistoryService.getDistinctClaimStatusValues().
    public List<String> getDistinctInvoiceStatusValues() {
        Set<String> distinct = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (SpareConsumptionChangeLog entry : spareConsumptionChangeLogRepository.findByFieldName(FIELD_INVOICE_STATUS)) {
            if (entry.getOldValue() != null && !entry.getOldValue().isBlank()) distinct.add(entry.getOldValue().trim());
            if (entry.getNewValue() != null && !entry.getNewValue().isBlank()) distinct.add(entry.getNewValue().trim());
        }
        return new ArrayList<>(distinct);
    }

    /**
     * True if oldStatus -> newStatus looks like a suspicious backward move.
     * Unlike WarrantyClaimHistoryService.isSuspiciousStatusChange(), there is
     * no terminal-exit exemption here - per this feature's own spec, landing
     * back on Cancelled (or Created) FROM a more-advanced status is itself
     * the suspicious case being asked for, not an always-legitimate exit.
     * Cancelled/Created share the same (lowest) rank, so Created -> Cancelled
     * itself is never flagged (nothing to regress from yet).
     */
    public static boolean isSuspiciousStatusChange(String oldStatus, String newStatus) {
        if (oldStatus == null || newStatus == null) return false;
        String oldKey = oldStatus.trim().toLowerCase();
        String newKey = newStatus.trim().toLowerCase();

        Integer oldRank = INVOICE_STATUS_RANK.get(oldKey);
        Integer newRank = INVOICE_STATUS_RANK.get(newKey);
        if (oldRank == null || newRank == null) return false; // unrecognized status - can't compare, don't guess

        return newRank < oldRank;
    }

    public List<SpareConsumptionDiscrepancyDTO> findFlaggedDiscrepancies() {
        return findFlaggedDiscrepancies(null, null);
    }

    // Kept as its own overload - see WarrantyClaimHistoryService's own
    // comment on the equivalent overload for why (getDiscrepancyTrend() and
    // the controller's existing status-only caller both still use it).
    public List<SpareConsumptionDiscrepancyDTO> findFlaggedDiscrepancies(String status) {
        return findFlaggedDiscrepancies(status, null);
    }

    /**
     * Walks every line item's own change history (grouped by Invoice Number +
     * Part No - the two fields that together uniquely identify a line, see
     * SpareConsumptionExcelService.importSpare()) and flags:
     *  - any invoiceStatus transition isSuspiciousStatusChange() catches
     *  - any rate/soldQty/value that decreases between two uploads
     *
     * reviewed (2026-08-07, review workflow) narrows to discrepancies whose
     * isReviewed flag matches exactly - null means "don't filter." See
     * WarrantyClaimHistoryService's equivalent overload for the same
     * null-reads-as-not-reviewed convention.
     */
    public List<SpareConsumptionDiscrepancyDTO> findFlaggedDiscrepancies(String status, Boolean reviewed) {
        List<SpareConsumptionChangeLog> all = spareConsumptionChangeLogRepository.findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc();

        Map<String, List<SpareConsumptionChangeLog>> byLine = new LinkedHashMap<>();
        for (SpareConsumptionChangeLog entry : all) {
            String key = entry.getInvoiceNumber() + "|" + entry.getPartNumber();
            byLine.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        }

        List<SpareConsumptionDiscrepancyDTO> flagged = new ArrayList<>();

        for (List<SpareConsumptionChangeLog> entries : byLine.values()) {
            // Entries within one line are already ordered by changedAt (see
            // findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc), so
            // no re-sort needed.
            for (SpareConsumptionChangeLog entry : entries) {
                if (FIELD_INVOICE_STATUS.equals(entry.getFieldName())) {
                    if (isSuspiciousStatusChange(entry.getOldValue(), entry.getNewValue())) {
                        flagged.add(toDto(entry, "Invoice Status moved backward: " + entry.getOldValue() + " → " + entry.getNewValue()));
                    }
                } else if (FIELD_RATE.equals(entry.getFieldName()) || FIELD_SOLD_QTY.equals(entry.getFieldName()) || FIELD_VALUE.equals(entry.getFieldName())) {
                    Double oldAmt = parseAmount(entry.getOldValue());
                    Double newAmt = parseAmount(entry.getNewValue());
                    if (oldAmt != null && newAmt != null && newAmt < oldAmt) {
                        String label = FIELD_RATE.equals(entry.getFieldName()) ? "Rate"
                                : FIELD_SOLD_QTY.equals(entry.getFieldName()) ? "Sold Qty" : "Value";
                        flagged.add(toDto(entry, label + " decreased: " + entry.getOldValue() + " → " + entry.getNewValue()));
                    }
                }
            }
        }

        if (status != null && !status.isBlank()) {
            String trimmed = status.trim();
            flagged = flagged.stream()
                    .filter(e -> FIELD_INVOICE_STATUS.equals(e.getFieldName())
                            && (trimmed.equalsIgnoreCase(e.getOldValue()) || trimmed.equalsIgnoreCase(e.getNewValue())))
                    .collect(Collectors.toList());
        }

        if (reviewed != null) {
            flagged = flagged.stream()
                    .filter(e -> reviewed.equals(Boolean.TRUE.equals(e.getIsReviewed())))
                    .collect(Collectors.toList());
        }

        return flagged;
    }

    private SpareConsumptionDiscrepancyDTO toDto(SpareConsumptionChangeLog entry, String reason) {
        return new SpareConsumptionDiscrepancyDTO(
                entry.getId(), entry.getInvoiceNumber(), entry.getOrderNumber(), entry.getPartNumber(), entry.getFieldName(),
                entry.getOldValue(), entry.getNewValue(), entry.getChangedAt(), reason,
                entry.getIsReviewed(), entry.getReviewNote(), entry.getReviewedBy(), entry.getReviewedAt());
    }

    private Double parseAmount(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // Mirrors WarrantyClaimHistoryService.getDiscrepancyTrend() exactly - see
    // that class for the pattern. Branch is derived from invoiceNumber first
    // (TsvUtils.deriveBranchFromSpareInvoiceNumber - the validated primary
    // source for this entity, since ~40% of rows have a blank/placeholder
    // Order Number), falling back to orderNumber
    // (TsvUtils.deriveBranchFromKey) only when the invoice-number-based
    // derivation can't place it.
    public DiscrepancyTrendDTO getDiscrepancyTrend(Integer months) {
        int span = (months == null || months <= 0) ? DEFAULT_TREND_MONTHS : Math.min(months, MAX_TREND_MONTHS);
        LocalDate windowStart = LocalDate.now().withDayOfMonth(1).minusMonths(span - 1);

        List<LocalDateTime> inWindow = new ArrayList<>();
        Map<String, Long> branchCounts = new LinkedHashMap<>();
        for (SpareConsumptionDiscrepancyDTO d : findFlaggedDiscrepancies(null)) {
            if (d.getChangedAt() == null || d.getChangedAt().toLocalDate().isBefore(windowStart)) continue;
            inWindow.add(d.getChangedAt());
            String branch = TsvUtils.deriveBranchFromSpareInvoiceNumber(d.getInvoiceNumber());
            if (branch == null || branch.isBlank()) branch = TsvUtils.deriveBranchFromKey(d.getOrderNumber());
            branchCounts.merge((branch == null || branch.isBlank()) ? "Unknown" : branch, 1L, Long::sum);
        }

        return new DiscrepancyTrendDTO(span, inWindow.size(),
                DiscrepancyTrendUtil.monthlyBuckets(inWindow, span),
                DiscrepancyTrendUtil.toSortedBranchCounts(branchCounts));
    }

    // ---- Snapshot Viewer (requirement #2, 2026-08-07) ----
    // Mirrors WarrantyClaimHistoryService's equivalent methods exactly.

    public List<UploadBatch> getUploadBatches() {
        return uploadBatchRepository.findByEntityTypeOrderByUploadedAtDesc(ENTITY_TYPE);
    }

    public List<SpareConsumptionSnapshot> getSnapshot(Long uploadBatchId) {
        return spareConsumptionSnapshotRepository.findByUploadBatchId(uploadBatchId);
    }

    // ---- Review workflow (2026-08-07) ----
    // Mirrors WarrantyClaimHistoryService.setReviewed() exactly.

    public SpareConsumptionChangeLog setReviewed(Long changeLogId, boolean reviewed, String reviewedBy, String reviewNote) {
        Optional<SpareConsumptionChangeLog> found = spareConsumptionChangeLogRepository.findById(changeLogId);
        if (found.isEmpty()) return null;
        SpareConsumptionChangeLog entry = found.get();
        entry.setIsReviewed(reviewed);
        if (reviewed) {
            entry.setReviewedBy(reviewedBy);
            entry.setReviewNote(reviewNote);
            entry.setReviewedAt(LocalDateTime.now());
        } else {
            entry.setReviewedBy(null);
            entry.setReviewNote(null);
            entry.setReviewedAt(null);
        }
        return spareConsumptionChangeLogRepository.save(entry);
    }
}
