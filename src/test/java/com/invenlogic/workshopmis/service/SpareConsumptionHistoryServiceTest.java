package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.SpareConsumptionDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import com.invenlogic.workshopmis.repository.SpareConsumptionChangeLogRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionSnapshotRepository;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit coverage for SpareConsumptionHistoryService's own business rules,
 * independent of any real upload - real production data currently has zero
 * observed invoiceStatus values (every spare_consumption row is blank), so
 * (unlike WarrantyClaimHistoryStatusFilterTest, which reconciles against
 * real production history) there is nothing real to test the status-rank
 * logic against yet. Mocked repository only - no database touched.
 */
class SpareConsumptionHistoryServiceTest {

    private SpareConsumptionChangeLog entry(String invoiceNumber, String partNumber, String fieldName,
                                             String oldValue, String newValue, LocalDateTime changedAt) {
        SpareConsumptionChangeLog e = new SpareConsumptionChangeLog();
        e.setInvoiceNumber(invoiceNumber);
        e.setPartNumber(partNumber);
        e.setFieldName(fieldName);
        e.setOldValue(oldValue);
        e.setNewValue(newValue);
        e.setChangedAt(changedAt);
        return e;
    }

    // ---- isSuspiciousStatusChange() - pure rank logic, per this feature's
    // own spec example: "from a completed/approved-type status back to
    // Created or Cancelled" ----

    @Test
    void approvedBackToCreatedIsFlagged() {
        assertTrue(SpareConsumptionHistoryService.isSuspiciousStatusChange("Approved", "Created"));
    }

    @Test
    void completedBackToCancelledIsFlagged() {
        assertTrue(SpareConsumptionHistoryService.isSuspiciousStatusChange("Completed", "Cancelled"));
    }

    @Test
    void invoicedBackToPendingIsFlagged() {
        assertTrue(SpareConsumptionHistoryService.isSuspiciousStatusChange("Invoiced", "Pending"));
    }

    @Test
    void forwardMovementIsNeverFlagged() {
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("Created", "Approved"));
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("Approved", "Completed"));
    }

    @Test
    void createdToCancelledIsNotFlagged() {
        // Same (lowest) rank as Created per this service's own comment -
        // nothing to regress FROM yet, so an immediate cancellation is normal.
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("Created", "Cancelled"));
    }

    @Test
    void caseAndWhitespaceInsensitive() {
        assertTrue(SpareConsumptionHistoryService.isSuspiciousStatusChange("  APPROVED ", " created"));
    }

    @Test
    void unrecognizedStatusNeverFlags() {
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("SomeFutureStatus", "Created"));
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("Approved", "SomeFutureStatus"));
    }

    @Test
    void nullsNeverFlag() {
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange(null, "Created"));
        assertFalse(SpareConsumptionHistoryService.isSuspiciousStatusChange("Approved", null));
    }

    // ---- findFlaggedDiscrepancies() status filter ----

    @Test
    void statusFilterNarrowsToRowsWhoseOldOrNewInvoiceStatusMatches() {
        SpareConsumptionChangeLogRepository repo = mock(SpareConsumptionChangeLogRepository.class);
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 1, 9, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 1, 2, 9, 0);
        List<SpareConsumptionChangeLog> all = List.of(
                entry("INV-A", "PN-A", "invoiceStatus", "Approved", "Created", t2),
                entry("INV-B", "PN-B", "invoiceStatus", "Completed", "Cancelled", t2),
                entry("INV-C", "PN-C", "rate", "500.0", "100.0", t2)
        );
        when(repo.findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc()).thenReturn(all);

        SpareConsumptionHistoryService service = new SpareConsumptionHistoryService(
                repo, mock(UploadBatchRepository.class), mock(SpareConsumptionSnapshotRepository.class));

        List<SpareConsumptionDiscrepancyDTO> unfiltered = service.findFlaggedDiscrepancies();
        assertEquals(3, unfiltered.size(), "all 3 rows are independently suspicious (2 regressions + 1 rate decrease)");

        List<SpareConsumptionDiscrepancyDTO> filtered = service.findFlaggedDiscrepancies("Cancelled");
        assertEquals(1, filtered.size());
        assertEquals("INV-B", filtered.get(0).getInvoiceNumber());
    }

    @Test
    void noArgOverloadMatchesNullStatusOverload() {
        SpareConsumptionChangeLogRepository repo = mock(SpareConsumptionChangeLogRepository.class);
        when(repo.findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc()).thenReturn(List.of());
        SpareConsumptionHistoryService service = new SpareConsumptionHistoryService(
                repo, mock(UploadBatchRepository.class), mock(SpareConsumptionSnapshotRepository.class));
        assertEquals(service.findFlaggedDiscrepancies().size(), service.findFlaggedDiscrepancies(null).size());
    }

    // ---- getDistinctInvoiceStatusValues() ----

    @Test
    void distinctInvoiceStatusValuesAreDedupedAcrossOldAndNewCaseInsensitively() {
        SpareConsumptionChangeLogRepository repo = mock(SpareConsumptionChangeLogRepository.class);
        LocalDateTime t = LocalDateTime.of(2026, 1, 1, 9, 0);
        when(repo.findByFieldName("invoiceStatus")).thenReturn(List.of(
                entry("INV-A", "PN-A", "invoiceStatus", null, "Approved", t),
                entry("INV-B", "PN-B", "invoiceStatus", "approved", "Created", t),
                entry("INV-C", "PN-C", "invoiceStatus", "Created", "cancelled", t)
        ));

        SpareConsumptionHistoryService service = new SpareConsumptionHistoryService(
                repo, mock(UploadBatchRepository.class), mock(SpareConsumptionSnapshotRepository.class));
        List<String> statuses = service.getDistinctInvoiceStatusValues();

        assertEquals(3, statuses.size(), "Approved/Created/Cancelled, deduped case-insensitively: " + statuses);
        assertTrue(statuses.stream().noneMatch(String::isBlank));
    }
}
