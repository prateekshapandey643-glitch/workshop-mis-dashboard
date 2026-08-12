package com.invenlogic.workshopmis.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.invenlogic.workshopmis.entity.WarrantyClaim;

import java.util.List;
import java.util.Optional;

public interface WarrantyClaimRepository extends JpaRepository<WarrantyClaim, Long> {

    Optional<WarrantyClaim> findByJcNumberIgnoreCase(String jcNumber);

    // Powers the Report Builder's "Warranty Claim" data source and WarrantyClaimController.
    @Query("SELECT w FROM WarrantyClaim w WHERE " +
           "(:q IS NULL OR LOWER(w.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(w.claimNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(w.vehicleNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branch IS NULL OR LOWER(w.branch) = LOWER(CAST(:branch AS string))) " +
           "AND (:claimStatus IS NULL OR LOWER(w.claimStatus) = LOWER(CAST(:claimStatus AS string))) " +
           "ORDER BY w.id DESC")
    List<WarrantyClaim> search(@Param("q") String q, @Param("branch") String branch, @Param("claimStatus") String claimStatus, Pageable pageable);

    List<WarrantyClaim> findByClaimNumberIn(java.util.Collection<String> claimNumbers);

    // Powers WarrantyExcelService.importWarranty()'s blank-Claim-Number
    // fallback match (see its own comment) - the ~7% of rows with no Claim
    // Number yet can never be found via findByClaimNumberIn above, so this
    // is the only way a re-upload of one of them can update the existing
    // row instead of always inserting a fresh duplicate.
    List<WarrantyClaim> findByJcNumberIn(java.util.Collection<String> jcNumbers);

    long countByClaimStatusIgnoreCase(String claimStatus);
    List<WarrantyClaim> findByClaimStatusIgnoreCase(String claimStatus);
    
    @Query("SELECT SUM(w.claimAmount) FROM WarrantyClaim w")
    Double sumClaimAmount();

    @Query("SELECT SUM(w.approvedAmount) FROM WarrantyClaim w")
    Double sumApprovedAmount();

    @Query("SELECT SUM(w.settledAmount) FROM WarrantyClaim w")
    Double sumSettledAmount();

    // ---- NEW: AMC-specific queries, joined to JobCard.serviceType ----
    // "AMC" is never an exact serviceType value in the real data - it's
    // always something like "AMC - Dealer"/"AMC - TM" - so these (confirmed
    // only ever called with "AMC") match via LIKE instead of exact equality.
    // Left as plain @Query LIKE rather than Spring Data's "Containing"
    // keyword since these already need a custom @Query for the JobCard join.

    @Query("SELECT SUM(w.claimAmount) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%'))")
    Double sumClaimAmountByServiceType(@Param("serviceType") String serviceType);

    @Query("SELECT SUM(w.settledAmount) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%'))")
    Double sumSettledAmountByServiceType(@Param("serviceType") String serviceType);

    @Query("SELECT COUNT(w) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%')) AND LOWER(w.claimStatus) = LOWER(:claimStatus)")
    long countByServiceTypeAndClaimStatus(@Param("serviceType") String serviceType, @Param("claimStatus") String claimStatus);

    // ---- List versions, for drill-down click on the summary tiles ----

    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) = LOWER(:serviceType) ORDER BY w.id DESC")
    List<WarrantyClaim> findByServiceType(@Param("serviceType") String serviceType);

    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) = LOWER(:serviceType) AND LOWER(w.claimStatus) = LOWER(:claimStatus) ORDER BY w.id DESC")
    List<WarrantyClaim> findByServiceTypeAndClaimStatus(@Param("serviceType") String serviceType, @Param("claimStatus") String claimStatus);

    // "Pending" = claim not yet (fully) settled - settledAmount is null or less than the claimed amount.
    @Query("SELECT w FROM WarrantyClaim w WHERE w.settledAmount IS NULL OR w.settledAmount < COALESCE(w.claimAmount, 0) ORDER BY w.id DESC")
    List<WarrantyClaim> findNotFullySettled();

    // LIKE (not exact match) - see the AMC-specific queries' comment above;
    // this one is also confirmed only ever called with "AMC".
    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%')) AND (w.settledAmount IS NULL OR w.settledAmount < COALESCE(w.claimAmount, 0)) ORDER BY w.id DESC")
    List<WarrantyClaim> findNotFullySettledByServiceType(@Param("serviceType") String serviceType);

    // True pending amount - same "not fully settled" predicate as
    // findNotFullySettled() above (not a blunt SUM(claimAmount)-SUM(settledAmount)
    // across every row, which the Pending Amount Analysis tile used to do and
    // which went multi-crore negative: plenty of claims are settled for MORE
    // than their claim amount, and those over-settlements silently dragged the
    // whole grand-total subtraction below zero even though none of those
    // claims are actually pending anything). Only rows the predicate selects
    // are summed, and each such row's own remainder is always >= 0, so this
    // can never go negative - and it now agrees with the drill-down list by
    // construction instead of using a different definition of "pending".
    @Query("SELECT COALESCE(SUM(COALESCE(w.claimAmount,0) - COALESCE(w.settledAmount,0)),0) FROM WarrantyClaim w " +
           "WHERE w.settledAmount IS NULL OR w.settledAmount < COALESCE(w.claimAmount,0)")
    Double sumPendingAmount();

    @Query("SELECT COALESCE(SUM(COALESCE(w.claimAmount,0) - COALESCE(w.settledAmount,0)),0) FROM WarrantyClaim w " +
           "JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) " +
           "WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%')) " +
           "AND (w.settledAmount IS NULL OR w.settledAmount < COALESCE(w.claimAmount,0))")
    Double sumPendingAmountByServiceType(@Param("serviceType") String serviceType);

    // See OtcSaleRepository.findMissingBranch() - same legacy-row backfill need.
    @Query("SELECT w FROM WarrantyClaim w WHERE w.branch IS NULL OR w.branch = ''")
    List<WarrantyClaim> findMissingBranch();

    // Powers the Warranty Analysis dashboard's Location/Claim Status
    // multi-select filters - branches/claimStatuses are pre-lowercased by the
    // controller before being passed in, same as JobCardInvoiceRepository.search().
    @Query("SELECT w FROM WarrantyClaim w WHERE " +
           "(:branches IS NULL OR LOWER(w.branch) IN :branches) " +
           "AND (:claimStatuses IS NULL OR LOWER(w.claimStatus) IN :claimStatuses) " +
           "ORDER BY w.id DESC")
    List<WarrantyClaim> findFiltered(@Param("branches") List<String> branches, @Param("claimStatuses") List<String> claimStatuses);

    // Same idea as findFiltered() above, scoped to one serviceType (via
    // JobCard) - powers the AMC Analysis dashboard's own Location/Claim
    // Status filters on top of its existing AMC scoping. LIKE (not exact
    // match) - see the AMC-specific queries' comment further up.
    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%')) " +
           "AND (:branches IS NULL OR LOWER(w.branch) IN :branches) " +
           "AND (:claimStatuses IS NULL OR LOWER(w.claimStatus) IN :claimStatuses) " +
           "ORDER BY w.id DESC")
    List<WarrantyClaim> findByServiceTypeFiltered(@Param("serviceType") String serviceType,
                                                   @Param("branches") List<String> branches,
                                                   @Param("claimStatuses") List<String> claimStatuses);

    // ---- AMC Analysis's real "AMC-or-FMS" scoping ----
    // Same real-data gap as JobCardRepository's own Either-suffixed methods
    // (see that interface's own comment) - joins to JobCard.serviceType, so
    // these need the same 21-job-card/32-warranty-claim FMS widening. See
    // audit_findings.md High #21.
    @Query("SELECT SUM(w.claimAmount) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))")
    Double sumClaimAmountByServiceTypeEither(@Param("kw1") String kw1, @Param("kw2") String kw2);

    @Query("SELECT SUM(w.settledAmount) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))")
    Double sumSettledAmountByServiceTypeEither(@Param("kw1") String kw1, @Param("kw2") String kw2);

    @Query("SELECT COUNT(w) FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE (LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))) AND LOWER(w.claimStatus) = LOWER(:claimStatus)")
    long countByServiceTypeEitherAndClaimStatus(@Param("kw1") String kw1, @Param("kw2") String kw2, @Param("claimStatus") String claimStatus);

    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE (LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))) AND (w.settledAmount IS NULL OR w.settledAmount < COALESCE(w.claimAmount, 0)) ORDER BY w.id DESC")
    List<WarrantyClaim> findNotFullySettledByServiceTypeEither(@Param("kw1") String kw1, @Param("kw2") String kw2);

    @Query("SELECT w FROM WarrantyClaim w JOIN JobCard j ON LOWER(w.jcNumber) = LOWER(j.jcNumber) WHERE (LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))) " +
           "AND (:branches IS NULL OR LOWER(w.branch) IN :branches) " +
           "AND (:claimStatuses IS NULL OR LOWER(w.claimStatus) IN :claimStatuses) " +
           "ORDER BY w.id DESC")
    List<WarrantyClaim> findByServiceTypeEitherFiltered(@Param("kw1") String kw1, @Param("kw2") String kw2,
                                                          @Param("branches") List<String> branches,
                                                          @Param("claimStatuses") List<String> claimStatuses);
}