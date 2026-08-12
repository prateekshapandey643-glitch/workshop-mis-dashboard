package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface SpareConsumptionChangeLogRepository extends JpaRepository<SpareConsumptionChangeLog, Long> {

    // Powers SpareConsumptionHistoryService.findFlaggedDiscrepancies() - that
    // needs every line item's own history grouped and ordered so it can
    // compare consecutive transitions, so this fetches the whole table
    // pre-sorted by (invoiceNumber, partNumber, changedAt) rather than one
    // line at a time - same idea as
    // WarrantyClaimChangeLogRepository.findAllByOrderByClaimNumberAscChangedAtAsc().
    List<SpareConsumptionChangeLog> findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc();

    // Powers the "Full Change History" screen. Same 4-derived-method split
    // (instead of one "@Query ... :param IS NULL OR ..." with nullable
    // LocalDate params) as WarrantyClaimChangeLogRepository, and for the
    // same reason - a single nullable-date @Query breaks with "cannot cast
    // type bytea to date" whenever both date params are left null (the most
    // common case), because Postgres has no non-null value anywhere to infer
    // the parameter's type from. See SpareConsumptionHistoryService.searchHistory()
    // for which one gets called for a given combination of filters.
    List<SpareConsumptionChangeLog> findAllByOrderByChangedAtDesc();

    List<SpareConsumptionChangeLog> findByInvoiceNumberContainingIgnoreCaseOrderByChangedAtDesc(String invoiceNumber);

    List<SpareConsumptionChangeLog> findByChangedAtBetweenOrderByChangedAtDesc(LocalDateTime from, LocalDateTime to);

    List<SpareConsumptionChangeLog> findByInvoiceNumberContainingIgnoreCaseAndChangedAtBetweenOrderByChangedAtDesc(
            String invoiceNumber, LocalDateTime from, LocalDateTime to);

    // Powers the Status filter dropdown on the Spare Consumption tab of Claim
    // History & Discrepancies - the real distinct invoiceStatus values are
    // derived from this table's own oldValue/newValue (see
    // SpareConsumptionHistoryService.getDistinctInvoiceStatusValues()), not
    // hardcoded.
    List<SpareConsumptionChangeLog> findByFieldName(String fieldName);
}
