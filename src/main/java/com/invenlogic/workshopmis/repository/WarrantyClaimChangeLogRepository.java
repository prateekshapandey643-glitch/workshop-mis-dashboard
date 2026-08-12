package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.WarrantyClaimChangeLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface WarrantyClaimChangeLogRepository extends JpaRepository<WarrantyClaimChangeLog, Long> {

    List<WarrantyClaimChangeLog> findByClaimNumberIgnoreCaseOrderByChangedAtAsc(String claimNumber);

    List<WarrantyClaimChangeLog> findByJcNumberIgnoreCaseOrderByChangedAtAsc(String jcNumber);

    // Powers WarrantyClaimHistoryService.findFlaggedDiscrepancies() - that
    // needs every claim's own history grouped and ordered so it can compare
    // consecutive transitions, so this fetches the whole table pre-sorted
    // rather than one claim at a time.
    List<WarrantyClaimChangeLog> findAllByOrderByClaimNumberAscChangedAtAsc();

    // Powers the "Full Change History" screen. Four derived methods (instead
    // of one "@Query ... :param IS NULL OR ..." with nullable LocalDate
    // params) deliberately - that approach broke with "cannot cast type
    // bytea to date" whenever BOTH date params were left null (the single
    // most common case - searching by claim number alone), because Postgres
    // has no non-null value anywhere to infer the parameter's type from.
    // Derived methods only ever bind concrete, non-null, correctly-typed
    // values - see WarrantyClaimHistoryService.searchHistory() for which one
    // gets called for a given combination of filters.
    List<WarrantyClaimChangeLog> findAllByOrderByChangedAtDesc();

    List<WarrantyClaimChangeLog> findByClaimNumberContainingIgnoreCaseOrderByChangedAtDesc(String claimNumber);

    List<WarrantyClaimChangeLog> findByChangedAtBetweenOrderByChangedAtDesc(LocalDateTime from, LocalDateTime to);

    List<WarrantyClaimChangeLog> findByClaimNumberContainingIgnoreCaseAndChangedAtBetweenOrderByChangedAtDesc(
            String claimNumber, LocalDateTime from, LocalDateTime to);

    // Powers the Status filter dropdown on Claim History & Discrepancies
    // (both tabs) - the real distinct claimStatus values are derived from
    // this table's own oldValue/newValue (see
    // WarrantyClaimHistoryService.getDistinctClaimStatusValues()), not
    // hardcoded, so a status this app has never seen doesn't silently appear
    // as a selectable-but-useless option, and a real one it HAS seen is
    // never missing.
    List<WarrantyClaimChangeLog> findByFieldName(String fieldName);
}
