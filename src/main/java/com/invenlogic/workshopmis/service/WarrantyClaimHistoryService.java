package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.DiscrepancyTrendDTO;
import com.invenlogic.workshopmis.dto.WarrantyClaimDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.entity.WarrantyClaimChangeLog;
import com.invenlogic.workshopmis.entity.WarrantyClaimSnapshot;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimChangeLogRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimSnapshotRepository;
import com.invenlogic.workshopmis.util.DiscrepancyTrendUtil;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

// Reads WarrantyClaimChangeLog (populated by WarrantyExcelService on every
// import) to answer two things: the raw change timeline for one claim/job
// card, and which changes across ALL claims look suspicious given the real
// claim status lifecycle - confirmed with business 2026-08-05.
@Service
public class WarrantyClaimHistoryService {

    private static final String ENTITY_TYPE = "WARRANTY_CLAIM"; // see UploadBatch.entityType's own comment

    private final WarrantyClaimChangeLogRepository warrantyClaimChangeLogRepository;
    private final UploadBatchRepository uploadBatchRepository;
    private final WarrantyClaimSnapshotRepository warrantyClaimSnapshotRepository;

    public WarrantyClaimHistoryService(WarrantyClaimChangeLogRepository warrantyClaimChangeLogRepository,
                                        UploadBatchRepository uploadBatchRepository,
                                        WarrantyClaimSnapshotRepository warrantyClaimSnapshotRepository) {
        this.warrantyClaimChangeLogRepository = warrantyClaimChangeLogRepository;
        this.uploadBatchRepository = uploadBatchRepository;
        this.warrantyClaimSnapshotRepository = warrantyClaimSnapshotRepository;
    }

    // Forward chain: Created -> Submitted -> Sent to TM -> Awaiting Approval
    // -> [Under Change / Validated / Accepted are synonyms for the same
    // "Approved/Change (ACW)" stage] -> Settled (final).
    private static final Map<String, Integer> CLAIM_STATUS_RANK = Map.ofEntries(
            Map.entry("created", 0),
            Map.entry("submitted", 1),
            Map.entry("sent to tm", 2),
            Map.entry("awaiting approval", 3),
            Map.entry("under change", 4),
            Map.entry("validated", 4),
            Map.entry("accepted", 4),
            Map.entry("settled", 5)
    );

    // Reachable from ANY forward stage - never rank-compared against each
    // other, and never flagged on their own (exiting is always legitimate).
    private static final Set<String> CLAIM_STATUS_TERMINAL_EXIT = Set.of(
            "rejected", "declined", "declined by tm", "cancelled", "not validated"
    );

    private static final String SETTLED = "settled";
    private static final String FIELD_CLAIM_STATUS = "claimStatus";
    private static final String FIELD_CLAIM_AMOUNT = "claimAmount";
    private static final String FIELD_APPROVED_AMOUNT = "approvedAmount";
    private static final String FIELD_SETTLED_AMOUNT = "settledAmount";

    // Discrepancy Trend panel defaults - see getDiscrepancyTrend() below.
    private static final int DEFAULT_TREND_MONTHS = 6;
    private static final int MAX_TREND_MONTHS = 24;

    public List<WarrantyClaimChangeLog> getHistoryForClaim(String claimNumber) {
        return warrantyClaimChangeLogRepository.findByClaimNumberIgnoreCaseOrderByChangedAtAsc(claimNumber);
    }

    public List<WarrantyClaimChangeLog> getHistoryForJobCard(String jcNumber) {
        return warrantyClaimChangeLogRepository.findByJcNumberIgnoreCaseOrderByChangedAtAsc(jcNumber);
    }

    // Powers the "Full Change History" screen - every detected change (not
    // just flagged ones), optionally narrowed to one claim and/or a date
    // range, most recent first. Dispatches to one of 4 derived-query methods
    // rather than a single nullable-parameter @Query - see
    // WarrantyClaimChangeLogRepository's own comment for why.
    //
    // status (added for the Status filter on both Claim History tabs) is
    // applied as a final in-memory filter, not a 5th/6th/7th/8th derived
    // query variant - this table is tiny (a few hundred rows total across
    // the whole app, since it only grows one row per detected field change,
    // not per claim), so there's no real cost to filtering after the fetch,
    // and it avoids doubling the already-sizeable derived-method combination
    // count above for a String param that (unlike LocalDate) doesn't hit the
    // Postgres null-parameter-type-inference bug those 4 methods exist to
    // dodge in the first place.
    public List<WarrantyClaimChangeLog> searchHistory(String claimNumber, LocalDate fromDate, LocalDate toDate, String status) {
        String trimmed = (claimNumber == null || claimNumber.isBlank()) ? null : claimNumber.trim();
        boolean hasDateFilter = fromDate != null || toDate != null;
        // A practical (1900-9999), not Java's actual LocalDateTime.MIN/MAX,
        // open-ended bound whenever only one side of the range is given -
        // MIN/MAX (year +-999999999) overflows Postgres's real timestamp
        // range ("timestamp out of range") the moment only one side is set.
        // Keeps this to 2 branches on date presence instead of a 3rd
        // "from-only"/"to-only" combination.
        LocalDateTime from = (fromDate == null) ? LocalDateTime.of(1900, 1, 1, 0, 0) : fromDate.atStartOfDay();
        LocalDateTime to = (toDate == null) ? LocalDateTime.of(9999, 12, 31, 23, 59, 59) : toDate.atTime(23, 59, 59, 999_999_999);

        List<WarrantyClaimChangeLog> results;
        if (trimmed != null && hasDateFilter) {
            results = warrantyClaimChangeLogRepository.findByClaimNumberContainingIgnoreCaseAndChangedAtBetweenOrderByChangedAtDesc(trimmed, from, to);
        } else if (trimmed != null) {
            results = warrantyClaimChangeLogRepository.findByClaimNumberContainingIgnoreCaseOrderByChangedAtDesc(trimmed);
        } else if (hasDateFilter) {
            results = warrantyClaimChangeLogRepository.findByChangedAtBetweenOrderByChangedAtDesc(from, to);
        } else {
            results = warrantyClaimChangeLogRepository.findAllByOrderByChangedAtDesc();
        }

        return filterByClaimStatus(results, status);
    }

    // Shared by searchHistory()/findFlaggedDiscrepancies() - narrows to rows
    // whose OLD or NEW claimStatus value matches the selected status exactly
    // (case-insensitive), same convention as every other real-values-only
    // dropdown in this app (Location/Billing Type/etc.) - the dropdown itself
    // is only ever populated from getDistinctClaimStatusValues() below, so
    // there's no free-text typo/casing risk to guard against here.
    private List<WarrantyClaimChangeLog> filterByClaimStatus(List<WarrantyClaimChangeLog> rows, String status) {
        if (status == null || status.isBlank()) return rows;
        String trimmed = status.trim();
        return rows.stream()
                .filter(e -> FIELD_CLAIM_STATUS.equals(e.getFieldName())
                        && (trimmed.equalsIgnoreCase(e.getOldValue()) || trimmed.equalsIgnoreCase(e.getNewValue())))
                .collect(Collectors.toList());
    }

    // Real distinct claimStatus values ever recorded in the change log
    // (union of oldValue and newValue, not just newValue) - pulled from the
    // real data, not hardcoded, so a status this app has genuinely observed
    // (even one no claim currently holds, e.g. "Rejected" on a claim later
    // re-opened) stays filterable, and nothing fictional is ever offered.
    public List<String> getDistinctClaimStatusValues() {
        Set<String> distinct = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (WarrantyClaimChangeLog entry : warrantyClaimChangeLogRepository.findByFieldName(FIELD_CLAIM_STATUS)) {
            if (entry.getOldValue() != null && !entry.getOldValue().isBlank()) distinct.add(entry.getOldValue().trim());
            if (entry.getNewValue() != null && !entry.getNewValue().isBlank()) distinct.add(entry.getNewValue().trim());
        }
        return new ArrayList<>(distinct);
    }

    /**
     * True if oldStatus -> newStatus looks like a suspicious backward move
     * rather than a normal step forward or a normal exit (Rejected/Declined/
     * Declined by TM/Cancelled/Not Validated, reachable from anywhere).
     */
    public static boolean isSuspiciousStatusChange(String oldStatus, String newStatus) {
        if (oldStatus == null || newStatus == null) return false;
        String oldKey = oldStatus.trim().toLowerCase();
        String newKey = newStatus.trim().toLowerCase();

        if (CLAIM_STATUS_TERMINAL_EXIT.contains(newKey)) return false; // exiting is always legitimate

        Integer newRank = CLAIM_STATUS_RANK.get(newKey);
        if (newRank == null) return false; // unrecognized status - can't compare, don't guess

        if (CLAIM_STATUS_TERMINAL_EXIT.contains(oldKey)) return true; // reopened from a terminal exit - the motivating example

        Integer oldRank = CLAIM_STATUS_RANK.get(oldKey);
        return oldRank != null && newRank < oldRank; // moved backward within the forward chain
    }

    /**
     * Walks every claim's own change history (grouped by claim number,
     * falling back to JC number for claims with no claim number - same
     * fallback WarrantyExcelService's own upsert key already uses) and flags:
     *  - any claimStatus transition isSuspiciousStatusChange() catches
     *  - any settledAmount that decreases between two uploads
     *  - any claimAmount/approvedAmount that changes after the claim had
     *    already reached Settled
     */
    public List<WarrantyClaimDiscrepancyDTO> findFlaggedDiscrepancies() {
        return findFlaggedDiscrepancies(null, null);
    }

    // status (added for the Status filter - see searchHistory()'s own
    // comment for why this is a post-computation in-memory filter rather
    // than pushed down into the query) narrows to discrepancies whose OLD or
    // NEW claimStatus value matches exactly (case-insensitive). The no-arg
    // overload above (used by the Overview landing page's badge count, which
    // must always reflect the TRUE total regardless of whatever filter is
    // active on the Claim History screen) is unaffected. Kept as its own
    // overload (rather than folding into the 2-arg version below) since
    // getDiscrepancyTrend() and the controller's existing status-only caller
    // both still use it.
    public List<WarrantyClaimDiscrepancyDTO> findFlaggedDiscrepancies(String status) {
        return findFlaggedDiscrepancies(status, null);
    }

    // reviewed (added 2026-08-07 for the review workflow) narrows to
    // discrepancies whose isReviewed flag matches exactly - null/omitted
    // means "don't filter, show both." A change-log row with a null
    // isReviewed (every row written before this feature existed) is treated
    // as NOT reviewed, same "null reads as not-reviewed everywhere" rule as
    // WarrantyClaimChangeLog's own comment on the field.
    public List<WarrantyClaimDiscrepancyDTO> findFlaggedDiscrepancies(String status, Boolean reviewed) {
        List<WarrantyClaimChangeLog> all = warrantyClaimChangeLogRepository.findAllByOrderByClaimNumberAscChangedAtAsc();

        Map<String, List<WarrantyClaimChangeLog>> byClaim = new LinkedHashMap<>();
        for (WarrantyClaimChangeLog entry : all) {
            String key = (entry.getClaimNumber() != null && !entry.getClaimNumber().isBlank())
                    ? "CLM:" + entry.getClaimNumber()
                    : "JC:" + entry.getJcNumber();
            byClaim.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        }

        List<WarrantyClaimDiscrepancyDTO> flagged = new ArrayList<>();

        for (List<WarrantyClaimChangeLog> entries : byClaim.values()) {
            // Entries within one claim are already ordered by changedAt (see
            // findAllByOrderByClaimNumberAscChangedAtAsc), so no re-sort needed.

            LocalDateTime settledAt = entries.stream()
                    .filter(e -> FIELD_CLAIM_STATUS.equals(e.getFieldName()) && SETTLED.equalsIgnoreCase(e.getNewValue()))
                    .map(WarrantyClaimChangeLog::getChangedAt)
                    .min(Comparator.naturalOrder())
                    .orElse(null);

            for (WarrantyClaimChangeLog entry : entries) {
                if (FIELD_CLAIM_STATUS.equals(entry.getFieldName())) {
                    if (isSuspiciousStatusChange(entry.getOldValue(), entry.getNewValue())) {
                        flagged.add(toDto(entry, "Status moved backward: " + entry.getOldValue() + " → " + entry.getNewValue()));
                    }
                } else if (FIELD_SETTLED_AMOUNT.equals(entry.getFieldName())) {
                    Double oldAmt = parseAmount(entry.getOldValue());
                    Double newAmt = parseAmount(entry.getNewValue());
                    if (oldAmt != null && newAmt != null && newAmt < oldAmt) {
                        flagged.add(toDto(entry, "Settled amount decreased: " + entry.getOldValue() + " → " + entry.getNewValue()));
                    }
                } else if ((FIELD_CLAIM_AMOUNT.equals(entry.getFieldName()) || FIELD_APPROVED_AMOUNT.equals(entry.getFieldName()))
                        && settledAt != null && entry.getChangedAt() != null && entry.getChangedAt().isAfter(settledAt)) {
                    flagged.add(toDto(entry, entry.getFieldName() + " changed after claim was already Settled: "
                                    + entry.getOldValue() + " → " + entry.getNewValue()));
                }
            }
        }

        if (status != null && !status.isBlank()) {
            String trimmed = status.trim();
            flagged = flagged.stream()
                    .filter(e -> FIELD_CLAIM_STATUS.equals(e.getFieldName())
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

    private WarrantyClaimDiscrepancyDTO toDto(WarrantyClaimChangeLog entry, String reason) {
        return new WarrantyClaimDiscrepancyDTO(
                entry.getId(), entry.getClaimNumber(), entry.getJcNumber(), entry.getFieldName(),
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

    // ---- Snapshot Viewer (requirement #2, 2026-08-07) ----

    /** Batch picker list - every past Warranty Claim upload, most recent first. */
    public List<UploadBatch> getUploadBatches() {
        return uploadBatchRepository.findByEntityTypeOrderByUploadedAtDesc(ENTITY_TYPE);
    }

    /** The full warranty_claim table exactly as it looked right after one specific upload. */
    public List<WarrantyClaimSnapshot> getSnapshot(Long uploadBatchId) {
        return warrantyClaimSnapshotRepository.findByUploadBatchId(uploadBatchId);
    }

    // ---- Review workflow (2026-08-07) ----

    /**
     * Marks (or un-marks) one flagged discrepancy as reviewed. changeLogId is
     * the underlying WarrantyClaimChangeLog row's own id (see
     * WarrantyClaimDiscrepancyDTO's own comment on why that's the identity a
     * discrepancy is referenced by). Returns null if no such row exists (the
     * controller maps that to 404) rather than throwing, matching this app's
     * existing convention of using GlobalExceptionHandler only for truly
     * unexpected errors.
     */
    public WarrantyClaimChangeLog setReviewed(Long changeLogId, boolean reviewed, String reviewedBy, String reviewNote) {
        Optional<WarrantyClaimChangeLog> found = warrantyClaimChangeLogRepository.findById(changeLogId);
        if (found.isEmpty()) return null;
        WarrantyClaimChangeLog entry = found.get();
        entry.setIsReviewed(reviewed);
        if (reviewed) {
            entry.setReviewedBy(reviewedBy);
            entry.setReviewNote(reviewNote);
            entry.setReviewedAt(LocalDateTime.now());
        } else {
            // Un-review clears the attribution too - a stale "Reviewed by X"
            // sitting on a row that's flagged as needing another look again
            // would be actively misleading.
            entry.setReviewedBy(null);
            entry.setReviewNote(null);
            entry.setReviewedAt(null);
        }
        return warrantyClaimChangeLogRepository.save(entry);
    }

    // Powers the "Discrepancy Trend" panel on the Overview/Upload landing
    // page (leadership review ask, 2026-08-07) - the same
    // findFlaggedDiscrepancies() list this class already computes for the
    // Claim History screen, just bucketed by month and by branch instead of
    // listed row-by-row. Branch is derived from jcNumber
    // (TsvUtils.deriveBranchFromKey - the same helper every other Warranty
    // Claim screen uses), since WarrantyClaimChangeLog itself doesn't carry
    // a branch column.
    public DiscrepancyTrendDTO getDiscrepancyTrend(Integer months) {
        int span = (months == null || months <= 0) ? DEFAULT_TREND_MONTHS : Math.min(months, MAX_TREND_MONTHS);
        LocalDate windowStart = LocalDate.now().withDayOfMonth(1).minusMonths(span - 1);

        List<LocalDateTime> inWindow = new ArrayList<>();
        Map<String, Long> branchCounts = new LinkedHashMap<>();
        for (WarrantyClaimDiscrepancyDTO d : findFlaggedDiscrepancies(null)) {
            if (d.getChangedAt() == null || d.getChangedAt().toLocalDate().isBefore(windowStart)) continue;
            inWindow.add(d.getChangedAt());
            String branch = TsvUtils.deriveBranchFromKey(d.getJcNumber());
            branchCounts.merge((branch == null || branch.isBlank()) ? "Unknown" : branch, 1L, Long::sum);
        }

        return new DiscrepancyTrendDTO(span, inWindow.size(),
                DiscrepancyTrendUtil.monthlyBuckets(inWindow, span),
                DiscrepancyTrendUtil.toSortedBranchCounts(branchCounts));
    }
}
