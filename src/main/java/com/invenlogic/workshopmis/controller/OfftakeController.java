package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/offtake")
public class OfftakeController {

    private final OfftakeRepository offtakeRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // See JobCardInvoiceController.DISTINCT_VALUE_FIELDS for why this is a
    // fixed whitelist rather than accepting any caller-supplied field name.
    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("partNumber", "partDescription", "warehouseName", "status", "lineItem", "branch");

    public OfftakeController(OfftakeRepository offtakeRepository) {
        this.offtakeRepository = offtakeRepository;
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for the full rationale.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, Offtake.class, field);
    }

    @GetMapping("/search")
    public List<Offtake> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> branches,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return offtakeRepository.search(
                blankToNull(q), lowerAll(branches), lowerAll(statuses),
                PageRequest.of(page, size));
    }

    // Same filters as search() above, but the true record count + total
    // amount across every matching row, not just whatever page is currently
    // on screen - the table/footer used to be hardcoded to size=1000 with no
    // pagination UI at all, silently showing only 1,000 of 1,942 real rows
    // (52%) with no indication anything was cut off. See
    // audit_findings.md High #25 and JobCardInvoiceController.searchSummary()
    // for the same pattern applied earlier to Job Card Invoices.
    @GetMapping("/search-summary")
    public Map<String, Object> searchSummary(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> branches,
            @RequestParam(required = false) List<String> statuses) {

        Object[] row = offtakeRepository.searchSummary(blankToNull(q), lowerAll(branches), lowerAll(statuses));

        Map<String, Object> result = new HashMap<>();
        result.put("totalRecords", row[0]);
        result.put("totalInvoiceAmount", row[1]);
        return result;
    }

    // See JobCardInvoiceController.lowerAll() for why this lowercases the
    // list itself rather than relying on LOWER() inside the query.
    private List<String> lowerAll(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        return values.stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    @PostMapping
    public Offtake add(@RequestBody Offtake offtake) {
        if (offtake.getOrderNumber() == null || offtake.getOrderNumber().isBlank()) {
            throw new IllegalArgumentException("Order # is required.");
        }
        return offtakeRepository.save(offtake);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        if (!offtakeRepository.existsById(id)) {
            throw new IllegalArgumentException("Offtake row not found: " + id);
        }
        offtakeRepository.deleteById(id);
    }

    // Cheap DISTINCT lookup to populate the Status pills without fetching
    // thousands of full rows just to read one column - same pattern as
    // JobCardInvoiceController.statusOptions().
    @GetMapping("/status-options")
    public List<String> statusOptions() {
        return offtakeRepository.distinctStatuses();
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
