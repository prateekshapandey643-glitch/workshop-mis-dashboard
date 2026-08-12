package com.invenlogic.workshopmis.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.invenlogic.workshopmis.entity.InvoiceCancel;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvoiceCancelRepository extends JpaRepository<InvoiceCancel, Long> {

    Optional<InvoiceCancel> findByJcNumberIgnoreCase(String jcNumber);

    // Batched existing-row lookup for the import upsert (InvoiceCancelExcelService) -
    // Invoice Number is this entity's natural key, same convention as JobCardInvoiceRepository.
    List<InvoiceCancel> findByInvoiceNumberIn(Collection<String> invoiceNumbers);

    // Powers the Report Builder's "Invoice Cancel" data source and InvoiceCancelController.
    @Query("SELECT i FROM InvoiceCancel i WHERE " +
           "(:q IS NULL OR LOWER(i.jcNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(i.invoiceNumber) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(i.cancelReason) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branch IS NULL OR LOWER(i.branch) = LOWER(CAST(:branch AS string))) " +
           "ORDER BY i.id DESC")
    List<InvoiceCancel> search(@Param("q") String q, @Param("branch") String branch, Pageable pageable);

    // Bulk lookup used by JobCardInvoiceController to enrich Job Card Invoice
    // rows with their cancel reason (batched by the caller if the JC# list is huge).
    List<InvoiceCancel> findByJcNumberIn(Collection<String> jcNumbers);

    @Query("SELECT SUM(i.invoiceAmount) FROM InvoiceCancel i")
    Double sumCancelledInvoiceAmount();

    @Query("SELECT i.branch, SUM(i.invoiceAmount) FROM InvoiceCancel i GROUP BY i.branch")
    List<Object[]> cancelAmountByBranch();

    @Query("SELECT i.serviceAdvisor, SUM(i.invoiceAmount) FROM InvoiceCancel i GROUP BY i.serviceAdvisor")
    List<Object[]> cancelAmountByAdvisor();

    @Query("SELECT i.cancelReason, COUNT(i) FROM InvoiceCancel i GROUP BY i.cancelReason")
    List<Object[]> countByReason();
}