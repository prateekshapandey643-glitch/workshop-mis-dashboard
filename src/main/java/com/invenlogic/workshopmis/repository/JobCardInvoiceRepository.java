package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.JobCardInvoice;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface JobCardInvoiceRepository extends JpaRepository<JobCardInvoice, Long> {

    List<JobCardInvoice> findByInvoiceNumberIn(Collection<String> invoiceNumbers);

    // Search is scoped to JC Number only (by design) - Invoice #/Vehicle/Chassis
    // are no longer matched here, use the dedicated columns for that.
    //
    // fromDate/toDate/claimTypes all filter server-side (not client-side after
    // fetching a capped page) - this matters because this table can have tens of
    // thousands of rows and a re-upload of an existing invoice keeps its original id,
    // so rows matching a filter are NOT necessarily near the top of an id-ordered
    // page. claimTypes in particular was being filtered only on whatever page had
    // already been fetched, so the Billing Type checkboxes looked broken whenever
    // the matching rows weren't in the first 1000 - fixed by pushing the filter
    // into the query itself. Ordering by invoiceDate first (then id) also means
    // today's uploads surface at the top of the default (unfiltered) view.
    // branches/statuses/invoiceStatuses are pre-lowercased by the controller
    // before being passed in here (same reason claimTypes does an exact,
    // non-LOWER() match: JPQL can't apply LOWER() to one side of an IN and
    // expect it to match un-lowered list values, so the list itself has to
    // already be in the right case).
    // fromDate/toDate used to be plain "(:fromDate IS NULL OR i.invoiceDate
    // >= :fromDate)" params on one @Query, same idiom as branches/statuses/
    // etc above - but that idiom is unstable for LocalDate params in this
    // Hibernate/pgjdbc/Postgres combination: with no CAST, Postgres throws
    // "could not determine data type of parameter" whenever BOTH are null
    // (nothing non-null anywhere to infer the type from); adding
    // CAST(:fromDate AS date) fixes that but then throws "cannot cast type
    // bytea to date" on a LATER call in the same connection where they're
    // null again, once Postgres has cached a plan from an earlier call where
    // they held a real value (a server-side prepared-statement type-caching
    // conflict, not a value-dependent bug - see
    // WarrantyClaimChangeLogRepository's own history for the mirror image of
    // this). Split into 2 query variants instead, dispatched by the default
    // method below - one that never references :fromDate/:toDate at all
    // (used when neither is set) and one where they're always concrete,
    // non-null values (1900/9999 sentinel bounds substitute for whichever
    // side is missing) - avoids the ambiguous "(:param IS NULL OR ...)" form
    // for these two params entirely, in either direction.
    default List<JobCardInvoice> search(String q, List<String> branches, List<String> statuses,
                                         List<String> invoiceStatuses, LocalDate fromDate, LocalDate toDate,
                                         List<String> claimTypes, Pageable pageable) {
        if (fromDate == null && toDate == null) {
            return searchNoDateFilter(q, branches, statuses, invoiceStatuses, claimTypes, pageable);
        }
        LocalDate from = (fromDate == null) ? LocalDate.of(1900, 1, 1) : fromDate;
        LocalDate to = (toDate == null) ? LocalDate.of(9999, 12, 31) : toDate;
        return searchWithDateFilter(q, branches, statuses, invoiceStatuses, from, to, claimTypes, pageable);
    }

    @Query("SELECT i FROM JobCardInvoice i WHERE " +
           "(:q IS NULL OR LOWER(i.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(i.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(i.status) IN :statuses) " +
           "AND (:invoiceStatuses IS NULL OR LOWER(i.invoiceStatus) IN :invoiceStatuses) " +
           "AND (:claimTypes IS NULL OR i.claimType IN :claimTypes) " +
           "ORDER BY i.invoiceDate DESC NULLS LAST, i.id DESC")
    List<JobCardInvoice> searchNoDateFilter(@Param("q") String q, @Param("branches") List<String> branches,
                                             @Param("statuses") List<String> statuses, @Param("invoiceStatuses") List<String> invoiceStatuses,
                                             @Param("claimTypes") List<String> claimTypes, Pageable pageable);

    // fromDate/toDate are always concrete non-null values by the time this
    // runs (see the search() default method above) - a null i.invoiceDate
    // still correctly falls out of this range (NULL >= x is unknown, not
    // true), same exclusion behavior the old single-query version had for a
    // dateless row whenever a real filter was active.
    @Query("SELECT i FROM JobCardInvoice i WHERE " +
           "(:q IS NULL OR LOWER(i.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(i.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(i.status) IN :statuses) " +
           "AND (:invoiceStatuses IS NULL OR LOWER(i.invoiceStatus) IN :invoiceStatuses) " +
           "AND i.invoiceDate >= :fromDate AND i.invoiceDate <= :toDate " +
           "AND (:claimTypes IS NULL OR i.claimType IN :claimTypes) " +
           "ORDER BY i.invoiceDate DESC NULLS LAST, i.id DESC")
    List<JobCardInvoice> searchWithDateFilter(@Param("q") String q, @Param("branches") List<String> branches,
                                               @Param("statuses") List<String> statuses, @Param("invoiceStatuses") List<String> invoiceStatuses,
                                               @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate,
                                               @Param("claimTypes") List<String> claimTypes, Pageable pageable);

    long count();

    // Same filters as search() above (and the same date-CAST workaround via
    // 2 dispatched query variants - see search()'s own comment for why a
    // single "(:fromDate IS NULL OR ...)" query throws on this Postgres/
    // pgjdbc combination), but returns the TRUE count + total amount for the
    // whole matching set instead of one Pageable-sized page of full rows.
    // Backs /search-summary, which the frontend now calls alongside /search
    // so the footer total can never again silently reflect only whatever
    // page happened to be on screen (see audit_findings.md Critical #9).
    default Object[] searchSummary(String q, List<String> branches, List<String> statuses,
                                    List<String> invoiceStatuses, LocalDate fromDate, LocalDate toDate,
                                    List<String> claimTypes) {
        // A multi-column aggregate with no GROUP BY still comes back from
        // Hibernate as a one-row List<Object[]>, not a bare Object[] -
        // declaring these two @Query methods as returning Object[] directly
        // silently wraps the real [count, sum] pair inside an extra array
        // layer instead of throwing, so unwrap the single row here.
        if (fromDate == null && toDate == null) {
            return searchSummaryNoDateFilter(q, branches, statuses, invoiceStatuses, claimTypes).get(0);
        }
        LocalDate from = (fromDate == null) ? LocalDate.of(1900, 1, 1) : fromDate;
        LocalDate to = (toDate == null) ? LocalDate.of(9999, 12, 31) : toDate;
        return searchSummaryWithDateFilter(q, branches, statuses, invoiceStatuses, from, to, claimTypes).get(0);
    }

    @Query("SELECT COUNT(i), COALESCE(SUM(i.totalInvoicedAmount),0) FROM JobCardInvoice i WHERE " +
           "(:q IS NULL OR LOWER(i.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(i.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(i.status) IN :statuses) " +
           "AND (:invoiceStatuses IS NULL OR LOWER(i.invoiceStatus) IN :invoiceStatuses) " +
           "AND (:claimTypes IS NULL OR i.claimType IN :claimTypes)")
    List<Object[]> searchSummaryNoDateFilter(@Param("q") String q, @Param("branches") List<String> branches,
                                        @Param("statuses") List<String> statuses, @Param("invoiceStatuses") List<String> invoiceStatuses,
                                        @Param("claimTypes") List<String> claimTypes);

    @Query("SELECT COUNT(i), COALESCE(SUM(i.totalInvoicedAmount),0) FROM JobCardInvoice i WHERE " +
           "(:q IS NULL OR LOWER(i.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(i.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(i.status) IN :statuses) " +
           "AND (:invoiceStatuses IS NULL OR LOWER(i.invoiceStatus) IN :invoiceStatuses) " +
           "AND i.invoiceDate >= :fromDate AND i.invoiceDate <= :toDate " +
           "AND (:claimTypes IS NULL OR i.claimType IN :claimTypes)")
    List<Object[]> searchSummaryWithDateFilter(@Param("q") String q, @Param("branches") List<String> branches,
                                          @Param("statuses") List<String> statuses, @Param("invoiceStatuses") List<String> invoiceStatuses,
                                          @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate,
                                          @Param("claimTypes") List<String> claimTypes);

    // Lightweight lookups for populating filter dropdowns (Status pills, Billing
    // Type groups) - a DISTINCT at the database is far cheaper than fetching
    // thousands of full rows over HTTP just to read one column off each of them,
    // and (unlike /search) doesn't need the delay/cancel-reason enrichment either.
    @Query("SELECT DISTINCT i.status FROM JobCardInvoice i WHERE i.status IS NOT NULL AND i.status <> ''")
    List<String> distinctStatuses();

    @Query("SELECT DISTINCT i.claimType FROM JobCardInvoice i WHERE i.claimType IS NOT NULL AND i.claimType <> ''")
    List<String> distinctClaimTypes();

    @Query("SELECT SUM(i.totalInvoicedAmount) FROM JobCardInvoice i")
    Double sumTotalInvoicedAmount();

    @Query("SELECT SUM(i.totalTax) FROM JobCardInvoice i")
    Double sumTotalTax();

    @Query("SELECT SUM(i.labourAmount) FROM JobCardInvoice i")
    Double sumLabourAmount();

    @Query("SELECT SUM(i.spareAmount) FROM JobCardInvoice i")
    Double sumSpareAmount();

    // count() alone (used for the "Invoices" stat chip) is every stored
    // job-card-invoice record, whether or not it ever actually got invoiced -
    // 81% of the real 26,383 rows have neither invoiceDate nor invoiceNumber
    // set, a misleading headline given the section's own title ("Job Card
    // Invoices"). This counts only rows that genuinely carry evidence of an
    // invoice. See audit_findings.md Medium #29.
    @Query("SELECT COUNT(i) FROM JobCardInvoice i WHERE i.invoiceDate IS NOT NULL OR (i.invoiceNumber IS NOT NULL AND i.invoiceNumber <> '')")
    long countActuallyInvoiced();

    @Query("SELECT i.branch, SUM(i.totalInvoicedAmount) FROM JobCardInvoice i GROUP BY i.branch")
    List<Object[]> totalInvoicedAmountByBranch();

    // See OtcSaleRepository.findMissingBranch() - same legacy-row backfill need.
    @Query("SELECT i FROM JobCardInvoice i WHERE i.branch IS NULL OR i.branch = ''")
    List<JobCardInvoice> findMissingBranch();
}
