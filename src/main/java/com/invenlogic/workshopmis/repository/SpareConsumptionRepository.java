package com.invenlogic.workshopmis.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import java.util.Collection;
import java.util.List;

public interface SpareConsumptionRepository extends JpaRepository<SpareConsumption, Long> {

    // branches is pre-lowercased by the controller before being passed in here -
    // see JobCardInvoiceRepository.search()'s own comment for why.
    @Query("SELECT s FROM SpareConsumption s WHERE " +
           "(:q IS NULL OR LOWER(s.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.invoiceNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.partNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           // Partial/contains match (not exact) so a broad keyword like "AMC" or
           // "Prolife" catches every billing-type variant that contains it
           // (e.g. "TMCVAMC", "PROLIFE WTY", "PROLIFE EXCHANGE") - powers the
           // Warranty/AMC/Paid category + sub-keyword checkboxes on the frontend.
           "AND (:billingType IS NULL OR LOWER(s.billingType) LIKE LOWER(CONCAT('%',CAST(:billingType AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(s.branch) IN :branches) " +
           "ORDER BY s.id DESC")
    List<SpareConsumption> search(@Param("q") String q, @Param("billingType") String billingType, @Param("branches") List<String> branches, Pageable pageable);

    List<SpareConsumption> findByJcNumberIgnoreCase(String jcNumber);

    List<SpareConsumption> findByInvoiceNumberInOrOrderNumberIn(Collection<String> invoiceNumbers, Collection<String> orderNumbers);

    // Split into separate single-column lookups (each batched by the caller)
    // so a huge upload doesn't blow past Postgres/JDBC's ~65,535 bind-parameter
    // limit on a single combined IN...OR IN... query.
    List<SpareConsumption> findByInvoiceNumberIn(Collection<String> invoiceNumbers);

    List<SpareConsumption> findByOrderNumberIn(Collection<String> orderNumbers);

    @Query("SELECT SUM(s.labourAmount) FROM SpareConsumption s")
    Double sumLabourAmount();

    @Query("SELECT SUM(s.spareAmount) FROM SpareConsumption s")
    Double sumSpareAmount();

    @Query("SELECT SUM(s.totalInvoiceAmount) FROM SpareConsumption s")
    Double sumTotalInvoiceAmount();

    // Used to GROUP BY the raw s.billingType column directly - NULL and ''
    // (empty string) are DISTINCT groups in SQL, so a NULL-only fallback in
    // the controller ("Unspecified") left the 10,633 real rows whose
    // billing_type is '' (not NULL) rendering as a completely blank badge in
    // the breakdown table instead. COALESCE(NULLIF(TRIM(...),''), ...) here
    // (not in the controller) merges NULL/''/whitespace-only into the SAME
    // "Unspecified" group at the source, so there's one bucket with a
    // correctly summed count+amount instead of two confusingly-similar rows.
    // See audit_findings.md Medium #30.
    @Query("SELECT COALESCE(NULLIF(TRIM(s.billingType), ''), 'Unspecified'), COUNT(s), SUM(s.spareAmount) " +
           "FROM SpareConsumption s GROUP BY COALESCE(NULLIF(TRIM(s.billingType), ''), 'Unspecified')")
    List<Object[]> countAndAmountByBillingType();

    // "Pending" = not yet Paid out (Warranty/AMC claims still owed, or blank billing type) - excludes Paid rows.
    @Query("SELECT s FROM SpareConsumption s WHERE s.billingType IS NULL OR LOWER(s.billingType) <> 'paid' ORDER BY s.id DESC")
    List<SpareConsumption> findPending();

    @Query("SELECT SUM(s.totalInvoiceAmount) FROM SpareConsumption s WHERE s.billingType IS NULL OR LOWER(s.billingType) <> 'paid'")
    Double sumPendingTotalInvoiceAmount();

    // KNOWN STRUCTURAL DATA FACT (not a bug to "fix" via code): this is
    // always exactly 0 across every real row, because s.labourAmount itself
    // is always 0 - the real Spare Consumption source file is a per-line-item
    // spare PARTS invoice export that never carries a labour figure at all
    // (labour lives in job_card_invoice instead - see Critical #5, already
    // fixed by redirecting Revenue Summary's own Labour KPI there instead of
    // here). Redirecting THIS query to job_card_invoice.labourAmount instead
    // would mix two different "pending"/unpaid definitions (Spare
    // Consumption's own billingType-based scoping vs. Job Card Invoice's own,
    // unrelated one) rather than genuinely fix anything - so this stays as
    // an honest $0, not a fabricated number. See audit_findings.md Medium #34.
    @Query("SELECT SUM(s.labourAmount) FROM SpareConsumption s WHERE s.billingType IS NULL OR LOWER(s.billingType) <> 'paid'")
    Double sumPendingLabourAmount();

    @Query("SELECT SUM(s.spareAmount) FROM SpareConsumption s WHERE s.billingType IS NULL OR LOWER(s.billingType) <> 'paid'")
    Double sumPendingSpareAmount();

    // See OtcSaleRepository.findMissingBranch() - same legacy-row backfill need.
    @Query("SELECT s FROM SpareConsumption s WHERE s.branch IS NULL OR s.branch = ''")
    List<SpareConsumption> findMissingBranch();

    // Same filters as search() above (q/billingType/branches - no LocalDate
    // params here, so none of JobCardInvoiceRepository's date-CAST dispatch
    // complexity applies), but returns the TRUE count + total amount for the
    // whole matching set instead of one Pageable-sized page of full rows.
    // Backs /search-summary, added alongside real pagination so the footer
    // total no longer silently reflects only the first 5,000-row page (this
    // table has 140,278 rows) - see audit_findings.md Critical #12.
    @Query("SELECT COUNT(s), COALESCE(SUM(s.totalInvoiceAmount),0) FROM SpareConsumption s WHERE " +
           "(:q IS NULL OR LOWER(s.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.invoiceNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(s.partNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:billingType IS NULL OR LOWER(s.billingType) LIKE LOWER(CONCAT('%',CAST(:billingType AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(s.branch) IN :branches)")
    List<Object[]> searchSummary(@Param("q") String q, @Param("billingType") String billingType, @Param("branches") List<String> branches);
}