package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.Offtake;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OfftakeRepository extends JpaRepository<Offtake, Long> {

    List<Offtake> findByOrderNumberIn(Collection<String> orderNumbers);

    // branches/statuses are pre-lowercased by the controller before being
    // passed in here - see JobCardInvoiceRepository.search()'s own comment for why.
    @Query("SELECT o FROM Offtake o WHERE " +
           "(:q IS NULL OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.partNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.partDescription) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.vendorName) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(o.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(o.status) IN :statuses) " +
           "ORDER BY o.id DESC")
    List<Offtake> search(@Param("q") String q, @Param("branches") List<String> branches, @Param("statuses") List<String> statuses, Pageable pageable);

    // Same filters as search() above, but the true count + total amount
    // across every matching row, not just whatever page is on screen - powers
    // the section's own pagination footer, same pattern as
    // JobCardInvoiceRepository.searchSummary(). No LocalDate params here (no
    // server-side date filter on this section), so - unlike that method -
    // this doesn't need the 2-variant null-date dispatch trick; a single
    // @Query is fine. Still exposed as a default-method wrapper (not
    // @Query directly) purely to unwrap the single row the same way that
    // method does, since Hibernate returns List<Object[]> (not a bare
    // Object[]) for a multi-column aggregate with no GROUP BY - see that
    // method's own discovery of this. See audit_findings.md High #25.
    default Object[] searchSummary(String q, List<String> branches, List<String> statuses) {
        return searchSummaryRaw(q, branches, statuses).get(0);
    }

    @Query("SELECT COUNT(o), COALESCE(SUM(o.totalInvoiceAmount),0) FROM Offtake o WHERE " +
           "(:q IS NULL OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.partNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.partDescription) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(o.vendorName) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branches IS NULL OR LOWER(o.branch) IN :branches) " +
           "AND (:statuses IS NULL OR LOWER(o.status) IN :statuses)")
    List<Object[]> searchSummaryRaw(@Param("q") String q, @Param("branches") List<String> branches, @Param("statuses") List<String> statuses);

    @Query("SELECT SUM(o.totalInvoiceAmount) FROM Offtake o")
    Double sumTotalInvoiceAmount();

    @Query("SELECT SUM(o.totalTaxAmount) FROM Offtake o")
    Double sumTotalTaxAmount();

    @Query("SELECT o.warehouseName, SUM(o.totalInvoiceAmount) FROM Offtake o GROUP BY o.warehouseName")
    List<Object[]> totalAmountByWarehouse();

    @Query("SELECT o.branch, SUM(o.totalInvoiceAmount) FROM Offtake o GROUP BY o.branch")
    List<Object[]> totalAmountByBranch();

    // See OtcSaleRepository.findMissingBranch() - same legacy-row backfill need.
    @Query("SELECT o FROM Offtake o WHERE o.branch IS NULL OR o.branch = ''")
    List<Offtake> findMissingBranch();

    // Populates the Status pills - see JobCardInvoiceRepository.distinctStatuses().
    @Query("SELECT DISTINCT o.status FROM Offtake o WHERE o.status IS NOT NULL AND o.status <> ''")
    List<String> distinctStatuses();
}
