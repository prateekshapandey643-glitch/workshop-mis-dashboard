package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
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
@RequestMapping("/api/spare-consumption")
public class SpareConsumptionController {

    private final SpareConsumptionRepository spareConsumptionRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // See JobCardInvoiceController.DISTINCT_VALUE_FIELDS - same idea, scoped
    // to the columns worth offering as a pick-list (excludes near-unique
    // jcNumber/orderNumber/invoiceNumber).
    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("partNumber", "partDescription", "billingType", "branch");

    public SpareConsumptionController(SpareConsumptionRepository spareConsumptionRepository) {
        this.spareConsumptionRepository = spareConsumptionRepository;
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for why this queries the
    // database directly instead of relying on already-fetched rows.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, SpareConsumption.class, field);
    }

    @GetMapping("/search")
    public List<SpareConsumption> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String billingType,
            @RequestParam(required = false) List<String> branches,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return spareConsumptionRepository.search(blankToNull(q), blankToNull(billingType), lowerAll(branches), PageRequest.of(page, size));
    }

    // Shares /search's filter params (minus page/size) and returns the true
    // count + total amount for the WHOLE matching set, not just one page of
    // it. Note this covers only the server-side filters (q/billingType/
    // branches) - the frontend's multi-keyword Billing Type category filter
    // and Date range are still applied client-side on whatever page is
    // loaded (unchanged by this fix), so the frontend falls back to an
    // honestly-labeled page-local total when either of those is active
    // instead of presenting this endpoint's whole-table total as if it
    // accounted for them. See audit_findings.md Critical #12.
    @GetMapping("/search-summary")
    public Map<String, Object> searchSummary(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String billingType,
            @RequestParam(required = false) List<String> branches) {

        Object[] row = spareConsumptionRepository.searchSummary(blankToNull(q), blankToNull(billingType), lowerAll(branches)).get(0);

        Map<String, Object> result = new HashMap<>();
        result.put("totalRecords", row[0]);
        result.put("totalInvoiceAmount", row[1]);
        return result;
    }

    // See JobCardInvoiceController.lowerAll() for why this lowercases the list
    // itself rather than relying on LOWER() inside the query.
    private List<String> lowerAll(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        return values.stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        Map<String, Object> summary = new HashMap<>();
        summary.put("totalRecords", spareConsumptionRepository.count());
        summary.put("totalSpareAmount",
                spareConsumptionRepository.sumSpareAmount() != null ? spareConsumptionRepository.sumSpareAmount() : 0);
        summary.put("totalInvoiceAmount",
                spareConsumptionRepository.sumTotalInvoiceAmount() != null ? spareConsumptionRepository.sumTotalInvoiceAmount() : 0);
        return summary;
    }

    @PostMapping
    public SpareConsumption add(@RequestBody SpareConsumption spare) {
        boolean hasJc = spare.getJcNumber() != null && !spare.getJcNumber().isBlank();
        boolean hasOrder = spare.getOrderNumber() != null && !spare.getOrderNumber().isBlank();
        boolean hasInvoice = spare.getInvoiceNumber() != null && !spare.getInvoiceNumber().isBlank();
        if (!hasJc && !hasOrder && !hasInvoice) {
            throw new IllegalArgumentException("At least one of JC Number, Order Number or Invoice Number is required.");
        }
        return spareConsumptionRepository.save(spare);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        if (!spareConsumptionRepository.existsById(id)) {
            throw new IllegalArgumentException("Spare Consumption row not found: " + id);
        }
        spareConsumptionRepository.deleteById(id);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
