package com.invenlogic.workshopmis.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.invenlogic.workshopmis.entity.JobCard;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface JobCardRepository extends JpaRepository<JobCard, Long> {

    Optional<JobCard> findByJcNumberIgnoreCase(String jcNumber);

    // Powers the Report Builder's "Job Card" data source and JobCardController.
    @Query("SELECT j FROM JobCard j WHERE " +
           "(:q IS NULL OR LOWER(j.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(j.vehicleNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(j.serviceAdvisor) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branch IS NULL OR LOWER(j.branch) = LOWER(CAST(:branch AS string))) " +
           "AND (:status IS NULL OR LOWER(j.status) = LOWER(CAST(:status AS string))) " +
           "ORDER BY j.id DESC")
    List<JobCard> search(@Param("q") String q, @Param("branch") String branch, @Param("status") String status, Pageable pageable);

    List<JobCard> findByJcNumberIn(java.util.Collection<String> jcNumbers);

    long countByStatusIgnoreCase(String status);

    long countByServiceTypeIgnoreCase(String serviceType);

    // "AMC" is never an exact serviceType value in the real data - it's
    // always something like "AMC - Dealer"/"AMC - TM" - so every AMC-scoped
    // count/lookup in DashboardController uses these Containing variants
    // instead of the exact-match methods above (which stay as-is since
    // they're shared with Warranty/Paid/Running Repair's own exact-match
    // service types). "Containing" is a real Spring Data JPA derived-query
    // keyword (LIKE %x%), no @Query needed.
    long countByServiceTypeContainingIgnoreCase(String serviceType);

    long countByServiceTypeContainingIgnoreCaseAndStatusIgnoreCase(String serviceType, String status);

    long countByStatusIgnoreCaseAndBranchIgnoreCase(String status, String branch);
    long countByBranchIgnoreCaseAndStatusIgnoreCase(String branch, String status);
   
    
    long countByBranchIgnoreCase(String branch);

    

    List<JobCard> findByStatusIgnoreCase(String status);

    // Powers Drill Down Job Cards' 4th "Other" tile - real data has a status
    // beyond the 3 this section used to hardcode (Open/Closed/Cancelled),
    // e.g. "Completed" (currently 1 row), which was invisible from every
    // drill-down tile despite being counted in Job Card Summary's Total.
    // "Other" (not a hardcoded "Completed" tile) so this stays correct if a
    // different/additional status ever shows up too, not just today's one.
    // See audit_findings.md High #18.
    @Query("SELECT j FROM JobCard j WHERE j.status IS NULL OR LOWER(j.status) NOT IN ('open','closed','cancelled')")
    List<JobCard> findOtherStatusJobCards();

    List<JobCard> findByServiceTypeIgnoreCase(String serviceType);

    List<JobCard> findByServiceTypeIgnoreCaseAndStatusIgnoreCase(String serviceType, String status);

    long countByOpenDate(LocalDate openDate);
    
    long countByServiceTypeIgnoreCaseAndStatusIgnoreCase(
            String serviceType,
            String status
    );


    long countByStatusIgnoreCaseAndOpenDate(String status, LocalDate openDate);

    @Query("SELECT j.serviceAdvisor, COUNT(j) FROM JobCard j GROUP BY j.serviceAdvisor")
    List<Object[]> countJobCardsByAdvisor();

    // Powers "Service Advisor Performance" - used to show j.serviceAdvisor's
    // raw code (e.g. "CJP_2089314") with no join to the service_advisor
    // master table's real human name at all, despite the section's own
    // title. LEFT JOIN (not JOIN) plus a fallback to the raw code itself,
    // since 1 of the 42 real advisor codes on job_card has no match in
    // service_advisor at all (a genuinely untracked advisor) - falls back to
    // showing that code rather than silently dropping the row or showing a
    // blank. NULLIF(TRIM(...),'') (not a bare COALESCE) because a plain
    // COALESCE only catches a NULL advisor_name - 5 real advisor_id rows in
    // service_advisor have advisor_name stored as '' (empty/whitespace, not
    // NULL), which a bare COALESCE would happily pass through as a blank
    // display name instead of falling back - caught by this fix's own test.
    // MAX() on the joined name (not a bare SELECT) since JPQL requires every
    // non-grouped-by column to be wrapped in an aggregate - safe here since
    // advisor_id is unique in service_advisor (verified: at most one match
    // per code). Ad-hoc ON-condition join to an entity with no @ManyToOne
    // relationship - same pattern already used by WarrantyClaimRepository's
    // own JobCard join. See audit_findings.md Medium #28.
    @Query("SELECT j.serviceAdvisor, COALESCE(NULLIF(TRIM(MAX(a.advisorName)), ''), j.serviceAdvisor), COUNT(j) " +
           "FROM JobCard j LEFT JOIN ServiceAdvisor a ON LOWER(j.serviceAdvisor) = LOWER(a.advisorId) " +
           "GROUP BY j.serviceAdvisor")
    List<Object[]> countJobCardsByAdvisorWithName();


    @Query("SELECT j.branch, COUNT(j) FROM JobCard j GROUP BY j.branch")
    List<Object[]> countJobCardsByBranch();

    // See OtcSaleRepository.findMissingBranch() - same legacy-row backfill need.
    @Query("SELECT j FROM JobCard j WHERE j.branch IS NULL OR j.branch = ''")
    List<JobCard> findMissingBranch();

    // Powers the Job Card Summary dashboard's Location/Status/Date filters -
    // one flexible counting query instead of the combinatorial single-value
    // count methods above (countByBranchIgnoreCase, countByBranchIgnoreCaseAndStatusIgnoreCase,
    // etc., kept as-is since other dashboard endpoints still use them
    // directly). branches/statuses are pre-lowercased by the controller
    // before being passed in - see JobCardInvoiceRepository.search()'s own
    // comment for why.
    //
    // Used to be a single "(:fromDate IS NULL OR j.openDate >= :fromDate)"
    // query (same idiom as branches/statuses above) - but on this Postgres/
    // pgjdbc combination, Postgres can't determine the type of the bare `?`
    // used only in that "? IS NULL" check (there's no other type context for
    // it), so the very first call whose date param actually differs from
    // whatever an earlier cached call on this same prepared statement used
    // (e.g. a plain "no date" request had already cached the plan, then a
    // request WITH a real date came in, or vice versa) 500s with "could not
    // determine data type of parameter" - live-reproduced on every request
    // that included either date param, see audit_findings.md Critical #10.
    // Fixed the same way JobCardInvoiceRepository.search()/searchSummary()
    // already had to: 2 separate query variants (never sharing a prepared
    // statement, so there's nothing to conflict) dispatched by this default
    // method - one that never references fromDate/toDate at all (used when
    // neither is set), one where they're always concrete non-null values
    // (1900/9999 sentinel bounds substitute for whichever side is missing).
    default long countFiltered(List<String> branches, List<String> statuses, LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null && toDate == null) {
            return countFilteredNoDateFilter(branches, statuses);
        }
        LocalDate from = (fromDate == null) ? LocalDate.of(1900, 1, 1) : fromDate;
        LocalDate to = (toDate == null) ? LocalDate.of(9999, 12, 31) : toDate;
        return countFilteredWithDateFilter(branches, statuses, from, to);
    }

    @Query("SELECT COUNT(j) FROM JobCard j WHERE " +
           "(:branches IS NULL OR LOWER(j.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(j.status) IN :statuses)")
    long countFilteredNoDateFilter(@Param("branches") List<String> branches, @Param("statuses") List<String> statuses);

    // fromDate/toDate are always concrete non-null values by the time this
    // runs (see countFiltered() above) - a null j.openDate still correctly
    // falls out of this range (NULL >= x is unknown, not true), same
    // exclusion behavior the old single-query version had for a dateless row
    // whenever a real filter was active.
    @Query("SELECT COUNT(j) FROM JobCard j WHERE " +
           "(:branches IS NULL OR LOWER(j.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(j.status) IN :statuses) " +
           "AND j.openDate >= :fromDate AND j.openDate <= :toDate")
    long countFilteredWithDateFilter(@Param("branches") List<String> branches, @Param("statuses") List<String> statuses,
                                      @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    // Same idea as countFiltered() above but returning rows (not a count) and
    // scoped to one serviceType - powers the AMC Analysis dashboard's own
    // Location/Status filters on top of its existing AMC scoping. LIKE (not
    // exact match) for the same reason as countByServiceTypeContaining* above
    // - only used for "AMC" today, so safe to match this way directly rather
    // than needing a separate Containing-named method.
    @Query("SELECT j FROM JobCard j WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:serviceType,'%')) " +
           "AND (:branches IS NULL OR LOWER(j.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(j.status) IN :statuses) " +
           "ORDER BY j.id DESC")
    List<JobCard> findByServiceTypeFiltered(@Param("serviceType") String serviceType,
                                             @Param("branches") List<String> branches,
                                             @Param("statuses") List<String> statuses);

    // ---- AMC Analysis's real "AMC-or-FMS" scoping ----
    // The AMC Analysis section's own queries above used to check ONLY
    // "%AMC%", but real service_type also has "FMS - TM" (21 job cards) -
    // the rest of the app already treats FMS as part of the AMC business
    // category (e.g. Job Card Invoices' "Billing Type (Group)" AMC bucket
    // groups "TMCV FMS Claim" alongside "TMCV AMC Claim"; Spare Consumption's
    // AMC billing group does the same for "TMCVFMS"/"TMCVAMC"), so this was
    // stale/inconsistent rather than intentional. Two explicit keyword params
    // (not a List) since JPQL can't cleanly do a LIKE-per-element over a
    // parameter list - callers always pass ("AMC","FMS"). See
    // audit_findings.md High #21.
    @Query("SELECT COUNT(j) FROM JobCard j WHERE LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))")
    long countByServiceTypeContainingEitherIgnoreCase(@Param("kw1") String kw1, @Param("kw2") String kw2);

    @Query("SELECT COUNT(j) FROM JobCard j WHERE (LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))) " +
           "AND LOWER(j.status) = LOWER(:status)")
    long countByServiceTypeContainingEitherIgnoreCaseAndStatusIgnoreCase(@Param("kw1") String kw1, @Param("kw2") String kw2, @Param("status") String status);

    @Query("SELECT j FROM JobCard j WHERE (LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw1,'%')) OR LOWER(j.serviceType) LIKE LOWER(CONCAT('%',:kw2,'%'))) " +
           "AND (:branches IS NULL OR LOWER(j.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(j.status) IN :statuses) " +
           "ORDER BY j.id DESC")
    List<JobCard> findByServiceTypeContainingEitherFiltered(@Param("kw1") String kw1, @Param("kw2") String kw2,
                                                              @Param("branches") List<String> branches,
                                                              @Param("statuses") List<String> statuses);
}

