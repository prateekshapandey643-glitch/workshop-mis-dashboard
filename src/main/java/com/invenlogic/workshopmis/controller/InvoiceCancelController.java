package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.InvoiceCancel;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

// Read-only listing/search for InvoiceCancel rows - uploads themselves go
// through InvoiceCancelUploadController (/api/upload/invoice-cancel). Added
// so Report Builder can offer "Invoice Cancel" as its own data source.
@RestController
@RequestMapping("/api/invoice-cancel")
public class InvoiceCancelController {

    private final InvoiceCancelRepository invoiceCancelRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("branch", "cancelReason");

    public InvoiceCancelController(InvoiceCancelRepository invoiceCancelRepository) {
        this.invoiceCancelRepository = invoiceCancelRepository;
    }

    @GetMapping("/search")
    public List<InvoiceCancel> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String branch,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return invoiceCancelRepository.search(blankToNull(q), blankToNull(branch), PageRequest.of(page, size));
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for the full rationale.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, InvoiceCancel.class, field);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
