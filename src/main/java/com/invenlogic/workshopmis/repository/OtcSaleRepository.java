package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.OtcSale;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OtcSaleRepository extends JpaRepository<OtcSale, Long> {

    List<OtcSale> findByOrderNumberIn(Collection<String> orderNumbers);

    // branches/statuses are pre-lowercased by the controller before being
    // passed in here - see JobCardInvoiceRepository.search()'s own comment for why.
    @Query("SELECT o FROM OtcSale o WHERE " +
           "(:q IS NULL OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.chassisNo) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.account) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(o.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(o.status) IN :statuses) " +
           "ORDER BY o.id DESC")
    List<OtcSale> search(@Param("q") String q, @Param("branches") List<String> branches, @Param("statuses") List<String> statuses, Pageable pageable);

    // Same filters as search() above, but the true count + total order value
    // across every matching row, not just whatever page is on screen - powers
    // the section's own pagination footer, same pattern as
    // OfftakeRepository.searchSummary()/JobCardInvoiceRepository.searchSummary().
    // No LocalDate params here (no server-side date filter on this section),
    // so a single @Query is fine - no 2-variant null-date dispatch needed.
    // Still a default-method wrapper purely to unwrap the single row, since
    // Hibernate returns List<Object[]> (not a bare Object[]) for a
    // multi-column aggregate with no GROUP BY. See audit_findings.md High #27.
    default Object[] searchSummary(String q, List<String> branches, List<String> statuses) {
        return searchSummaryRaw(q, branches, statuses).get(0);
    }

    @Query("SELECT COUNT(o), COALESCE(SUM(o.orderValue),0) FROM OtcSale o WHERE " +
           "(:q IS NULL OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.chassisNo) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.account) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(o.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(o.status) IN :statuses)")
    List<Object[]> searchSummaryRaw(@Param("q") String q, @Param("branches") List<String> branches, @Param("statuses") List<String> statuses);

    @Query("SELECT SUM(o.orderValue) FROM OtcSale o")
    Double sumOrderValue();

    @Query("SELECT SUM(o.totalPartsAmount) FROM OtcSale o")
    Double sumTotalPartsAmount();

    @Query("SELECT o.branch, SUM(o.orderValue) FROM OtcSale o GROUP BY o.branch")
    List<Object[]> orderValueByBranch();

    @Query("SELECT o.status, COUNT(o) FROM OtcSale o GROUP BY o.status")
    List<Object[]> countByStatusGroup();

    // Rows imported before the JC/Order Number branch-parsing fix have a null
    // or blank branch and silently disappear from every Location filter - used
    // by the one-time backfill in AdminController to find just those rows.
    @Query("SELECT o FROM OtcSale o WHERE o.branch IS NULL OR o.branch = ''")
    List<OtcSale> findMissingBranch();

    // Populates the Status pills - see JobCardInvoiceRepository.distinctStatuses().
    @Query("SELECT DISTINCT o.status FROM OtcSale o WHERE o.status IS NOT NULL AND o.status <> ''")
    List<String> distinctStatuses();
}
