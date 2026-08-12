package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.InvoiceCancel;
import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.entity.JobCardInvoice;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import com.invenlogic.workshopmis.util.TsvUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/job-card-invoice")
public class JobCardInvoiceController {

    private final JobCardInvoiceRepository jobCardInvoiceRepository;
    private final JobCardRepository jobCardRepository;
    private final InvoiceCancelRepository invoiceCancelRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // Fields the Report Builder's "Pick a value" dropdown is allowed to ask
    // for distinct values of - deliberately excludes near-unique columns
    // (jcNumber, invoiceNumber, chassisNo) where a picklist wouldn't be
    // useful, and never accepts an arbitrary caller-supplied field name.
    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("vehicleNumber", "branch", "claimType", "status", "invoiceStatus");

    public JobCardInvoiceController(JobCardInvoiceRepository jobCardInvoiceRepository,
                                     JobCardRepository jobCardRepository,
                                     InvoiceCancelRepository invoiceCancelRepository) {
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
        this.jobCardRepository = jobCardRepository;
        this.invoiceCancelRepository = invoiceCancelRepository;
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> branches,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(required = false) List<String> invoiceStatuses,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) List<String> claimTypes,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        List<JobCardInvoice> results = jobCardInvoiceRepository.search(
                blankToNull(q), lowerAll(branches), lowerAll(statuses), lowerAll(invoiceStatuses),
                fromDate, toDate,
                (claimTypes == null || claimTypes.isEmpty()) ? null : claimTypes,
                PageRequest.of(page, size));

        return enrichWithReasons(results);
    }

    // Shares every filter param /search takes (minus page/size) and returns
    // the true count + total amount for the WHOLE matching set, not just one
    // page of it - the frontend calls this alongside /search so the footer
    // can show an always-correct total regardless of how many pages the
    // matching rows span. See audit_findings.md Critical #9.
    @GetMapping("/search-summary")
    public Map<String, Object> searchSummary(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> branches,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(required = false) List<String> invoiceStatuses,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) List<String> claimTypes) {

        Object[] row = jobCardInvoiceRepository.searchSummary(
                blankToNull(q), lowerAll(branches), lowerAll(statuses), lowerAll(invoiceStatuses),
                fromDate, toDate,
                (claimTypes == null || claimTypes.isEmpty()) ? null : claimTypes);

        Map<String, Object> result = new HashMap<>();
        result.put("totalRecords", row[0]);
        result.put("totalInvoicedAmount", row[1]);
        return result;
    }

    // branches/statuses/invoiceStatuses are matched case-insensitively (same as
    // every other single-value search param in this app) - since the query
    // itself can only LOWER() the column side of an IN, not the list side,
    // the list is lowercased here instead.
    private List<String> lowerAll(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        return values.stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    // Used to populate the Status pills and Billing Type dropdowns - a cheap
    // DISTINCT query instead of the frontend fetching thousands of full rows
    // (and triggering the reason-enrichment lookups below) just to build a filter list.
    @GetMapping("/status-options")
    public List<String> statusOptions() {
        return jobCardInvoiceRepository.distinctStatuses();
    }

    @GetMapping("/claim-type-options")
    public List<String> claimTypeOptions() {
        return jobCardInvoiceRepository.distinctClaimTypes();
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // returns every distinct real value for a whitelisted field, straight
    // from the database (not just whatever page of rows happens to be
    // loaded client-side), so e.g. picking "Vehicle" shows every vehicle
    // number that actually exists rather than only the first few thousand fetched.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, JobCardInvoice.class, field);
    }

    // Job Card Invoice itself has no reason columns - "why was it delayed" lives on
    // the JobCard record and "why was it cancelled" lives on the InvoiceCancel
    // record, both matched by the same JC #. This does two batched lookups (not
    // one query per row) and merges the reason text onto each invoice's JSON.
    private List<Map<String, Object>> enrichWithReasons(List<JobCardInvoice> results) {
        List<String> jcNumbers = results.stream()
                .map(JobCardInvoice::getJcNumber)
                .filter(jc -> jc != null && !jc.isBlank())
                .distinct()
                .collect(Collectors.toList());

        Map<String, String> delayReasonByJc = new HashMap<>();
        Map<String, String> cancelReasonByJc = new HashMap<>();

        // Chunked (not one big IN (...)) so this stays safe even if a page size
        // far larger than today's ever gets requested - same pattern used by the
        // Excel upload services for their own batched natural-key lookups.
        for (List<String> chunk : TsvUtils.chunk(jcNumbers, 5000)) {
            for (JobCard jc : jobCardRepository.findByJcNumberIn(chunk)) {
                if (jc.getJcNumber() != null && jc.getDelayReason() != null && !jc.getDelayReason().isBlank()) {
                    delayReasonByJc.put(jc.getJcNumber().toUpperCase(), jc.getDelayReason());
                }
            }
            for (InvoiceCancel ic : invoiceCancelRepository.findByJcNumberIn(chunk)) {
                if (ic.getJcNumber() != null && ic.getCancelReason() != null && !ic.getCancelReason().isBlank()) {
                    cancelReasonByJc.put(ic.getJcNumber().toUpperCase(), ic.getCancelReason());
                }
            }
        }

        List<Map<String, Object>> enriched = new java.util.ArrayList<>();
        for (JobCardInvoice inv : results) {
            String key = inv.getJcNumber() != null ? inv.getJcNumber().toUpperCase() : "";
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", inv.getId());
            row.put("jcNumber", inv.getJcNumber());
            row.put("invoiceNumber", inv.getInvoiceNumber());
            row.put("status", inv.getStatus());
            row.put("serviceType", inv.getServiceType());
            row.put("serviceAdvisorId", inv.getServiceAdvisorId());
            row.put("vehicleNumber", inv.getVehicleNumber());
            row.put("invoiceType", inv.getInvoiceType());
            row.put("invoiceStatus", inv.getInvoiceStatus());
            row.put("invoiceDate", inv.getInvoiceDate());
            row.put("invoiceCancelledDate", inv.getInvoiceCancelledDate());
            row.put("totalInvoicedAmount", inv.getTotalInvoicedAmount());
            row.put("totalTax", inv.getTotalTax());
            row.put("totalLabour", inv.getTotalLabour());
            row.put("paidLabour", inv.getPaidLabour());
            row.put("invoicedLabour", inv.getInvoicedLabour());
            row.put("spareAmount", inv.getSpareAmount());
            row.put("labourAmount", inv.getLabourAmount());
            row.put("chassisNo", inv.getChassisNo());
            row.put("claimType", inv.getClaimType());
            row.put("branch", inv.getBranch());
            row.put("delayReason", delayReasonByJc.get(key));
            row.put("cancelReason", cancelReasonByJc.get(key));
            enriched.add(row);
        }
        return enriched;
    }

    @PostMapping
    public JobCardInvoice add(@RequestBody JobCardInvoice invoice) {
        if ((invoice.getJcNumber() == null || invoice.getJcNumber().isBlank())
                && (invoice.getInvoiceNumber() == null || invoice.getInvoiceNumber().isBlank())) {
            throw new IllegalArgumentException("JC Number or Invoice Number is required.");
        }
        return jobCardInvoiceRepository.save(invoice);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        if (!jobCardInvoiceRepository.existsById(id)) {
            throw new IllegalArgumentException("Job Card Invoice not found: " + id);
        }
        jobCardInvoiceRepository.deleteById(id);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
