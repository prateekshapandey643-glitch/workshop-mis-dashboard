package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.WarrantyClaim;
import com.invenlogic.workshopmis.repository.WarrantyClaimRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

// Read-only listing/search for WarrantyClaim rows - uploads themselves go
// through WarrantyUploadController (/api/upload/warranty). Added so Report
// Builder can offer "Warranty Claim" as its own data source.
@RestController
@RequestMapping("/api/warranty-claim")
public class WarrantyClaimController {

    private final WarrantyClaimRepository warrantyClaimRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("claimStatus", "branch");

    public WarrantyClaimController(WarrantyClaimRepository warrantyClaimRepository) {
        this.warrantyClaimRepository = warrantyClaimRepository;
    }

    @GetMapping("/search")
    public List<WarrantyClaim> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String claimStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return warrantyClaimRepository.search(blankToNull(q), blankToNull(branch), blankToNull(claimStatus), PageRequest.of(page, size));
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for the full rationale.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, WarrantyClaim.class, field);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
