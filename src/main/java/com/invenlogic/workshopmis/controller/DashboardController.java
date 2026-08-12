package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.repository.WarrantyClaimRepository;
import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import org.springframework.web.bind.annotation.*;
import com.invenlogic.workshopmis.entity.WarrantyClaim;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;


@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final JobCardRepository jobCardRepository;
    @Autowired
    private final WarrantyClaimRepository warrantyClaimRepository;
    private final SpareConsumptionRepository spareConsumptionRepository;
    private final InvoiceCancelRepository invoiceCancelRepository;
    private final JobCardInvoiceRepository jobCardInvoiceRepository;
    private final OtcSaleRepository otcSaleRepository;
    private final OfftakeRepository offtakeRepository;

    public DashboardController(JobCardRepository jobCardRepository,
                                SpareConsumptionRepository spareConsumptionRepository,
                                WarrantyClaimRepository warrantyClaimRepository,
                                InvoiceCancelRepository invoiceCancelRepository,
                                JobCardInvoiceRepository jobCardInvoiceRepository,
                                OtcSaleRepository otcSaleRepository,
                                OfftakeRepository offtakeRepository) {
        this.jobCardRepository = jobCardRepository;
        this.spareConsumptionRepository = spareConsumptionRepository;
        this.warrantyClaimRepository = warrantyClaimRepository;
        this.invoiceCancelRepository = invoiceCancelRepository;
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
        this.otcSaleRepository = otcSaleRepository;
        this.offtakeRepository = offtakeRepository;
    }

    @GetMapping("/revenue-summary")
    public Map<String, Object> getRevenueSummary() {

        Map<String, Object> summary = new HashMap<>();

        // Labour revenue comes from Job Card Invoice, not Spare Consumption -
        // spare_consumption.labour_amount is hardcoded to 0 at import time
        // for every row (that source export only has spare-part line items,
        // no labour figure - see SpareConsumptionExcelService), so this tile
        // was permanently showing $0 while the real labour money sat one
        // query away, already correctly summed by
        // job-card-invoice-summary's own totalLabourAmount. See
        // audit_findings.md Critical #5.
        Double labourAmount = jobCardInvoiceRepository.sumLabourAmount();
        summary.put("totalLabourAmount", labourAmount != null ? labourAmount : 0);

        summary.put("totalSpareAmount",
                spareConsumptionRepository.sumSpareAmount() != null
                        ? spareConsumptionRepository.sumSpareAmount()
                        : 0);

        summary.put("totalInvoiceAmount",
                spareConsumptionRepository.sumTotalInvoiceAmount() != null
                        ? spareConsumptionRepository.sumTotalInvoiceAmount()
                        : 0);

        // row[0] is never null/blank now - countAndAmountByBillingType()
        // itself merges NULL and '' (empty string) into one "Unspecified"
        // group at the query level (see that method's own comment and
        // audit_findings.md Medium #30 - a bare NULL fallback here used to
        // miss the 10,633 real rows whose billing_type is '' rather than
        // NULL, which rendered as a completely blank badge).
        List<Map<String, Object>> billingTypeList = new ArrayList<>();
        for (Object[] row : spareConsumptionRepository.countAndAmountByBillingType()) {
            Map<String, Object> map = new HashMap<>();
            map.put("billingType", row[0]);
            map.put("count", row[1]);
            map.put("amount", row[2]);
            billingTypeList.add(map);
        }
        summary.put("billingTypeBreakdown", billingTypeList);

        return summary;
    }

    // Used to group by (and return) only j.serviceAdvisor's raw code (e.g.
    // "CJP_2089314") with no join to the service_advisor master table's real
    // human name at all, despite this section being titled "Service Advisor
    // Performance". See JobCardRepository.countJobCardsByAdvisorWithName()'s
    // own comment and audit_findings.md Medium #28.
    @GetMapping("/advisor-performance")
    public List<Map<String, Object>> getAdvisorPerformance() {

        List<Object[]> results = jobCardRepository.countJobCardsByAdvisorWithName();

        List<Map<String, Object>> response = new ArrayList<>();

        for (Object[] row : results) {

            Map<String, Object> map = new HashMap<>();

            map.put("advisorCode", row[0]);
            map.put("serviceAdvisor", row[1]);
            map.put("totalJobCards", row[2]);

            response.add(map);
        }

        return response;
    }
    
    
    
    @GetMapping("/invoice-cancel-summary")
    public Map<String, Object> getInvoiceCancelSummary() {

        Map<String, Object> summary = new HashMap<>();

        summary.put("totalCancelledInvoices",
                invoiceCancelRepository.count());

        summary.put("totalCancelledAmount",
                invoiceCancelRepository.sumCancelledInvoiceAmount() != null
                        ? invoiceCancelRepository.sumCancelledInvoiceAmount()
                        : 0);

        List<Map<String, Object>> reasonList = new ArrayList<>();

        for (Object[] row : invoiceCancelRepository.countByReason()) {

            Map<String, Object> map = new HashMap<>();
            map.put("reason", row[0]);
            map.put("count", row[1]);

            reasonList.add(map);
        }

        summary.put("reasonWiseCount", reasonList);

        List<Map<String, Object>> branchList = new ArrayList<>();

        for (Object[] row : invoiceCancelRepository.cancelAmountByBranch()) {

            Map<String, Object> map = new HashMap<>();
            map.put("branch", row[0]);
            map.put("amount", row[1]);

            branchList.add(map);
        }

        summary.put("branchWiseAmount", branchList);

        List<Map<String, Object>> advisorList = new ArrayList<>();

        for (Object[] row : invoiceCancelRepository.cancelAmountByAdvisor()) {

            Map<String, Object> map = new HashMap<>();
            map.put("serviceAdvisor", row[0]);
            map.put("amount", row[1]);

            advisorList.add(map);
        }

        summary.put("advisorWiseAmount", advisorList);

        return summary;
    }
    
    // Rewritten from single branch/status/date=yesterday params to real
    // multi-select (branches/statuses as List<String>, plus an actual
    // fromDate/toDate range) - the old From/To date inputs on this dashboard
    // looked like they worked but were silently ignored (this endpoint never
    // accepted them), and the single branch/status params couldn't express
    // "Indore + Bhopal" or "Open + Closed" at once. Uses the new
    // JobCardRepository.countFiltered() instead of the combinatorial
    // countByXAndY methods (those are kept as-is - other dashboard endpoints
    // still call them directly).
    @GetMapping("/job-summary")
    public Map<String, Object> getJobCardSummary(
            @RequestParam(required = false) List<String> branches,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {

        Map<String, Object> summary = new HashMap<>();

        List<String> lowerBranches = lowerAll(branches);
        List<String> lowerStatuses = lowerAll(statuses);

        long total = jobCardRepository.countFiltered(lowerBranches, null, fromDate, toDate);
        long open = jobCardRepository.countFiltered(lowerBranches, List.of("open"), fromDate, toDate);
        long closed = jobCardRepository.countFiltered(lowerBranches, List.of("closed"), fromDate, toDate);
        long cancelled = jobCardRepository.countFiltered(lowerBranches, List.of("cancelled"), fromDate, toDate);

        summary.put("totalJobCards", total);
        summary.put("openJobCards", open);
        summary.put("closedJobCards", closed);
        summary.put("cancelledJobCards", cancelled);

        summary.put("filterBranches", (branches == null || branches.isEmpty()) ? List.of("All") : branches);
        summary.put("filterStatuses", (statuses == null || statuses.isEmpty()) ? List.of("All") : statuses);

        if (lowerStatuses != null) {
            summary.put("selectedStatusCount", jobCardRepository.countFiltered(lowerBranches, lowerStatuses, fromDate, toDate));
        }

        return summary;
    }

    private List<String> lowerAll(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        return values.stream().map(String::toLowerCase).collect(java.util.stream.Collectors.toList());
    }

 // Dashboard 2: Open Job Card breakdown
    @GetMapping("/open-summary")
    public Map<String,Object> getOpenSummary(){

        Map<String,Object> summary = new HashMap<>();

        summary.put("totalOpenJobCards", jobCardRepository.countByStatusIgnoreCase("Open"));
        summary.put("amcOpenJobCards", jobCardRepository.countByServiceTypeContainingIgnoreCaseAndStatusIgnoreCase("AMC","Open"));
        summary.put("warrantyOpenJobCards", jobCardRepository.countByServiceTypeIgnoreCaseAndStatusIgnoreCase("Warranty","Open"));
        summary.put("paidOpenJobCards", jobCardRepository.countByServiceTypeIgnoreCaseAndStatusIgnoreCase("Paid","Open"));
        summary.put("runningRepairJobCards", jobCardRepository.countByServiceTypeIgnoreCaseAndStatusIgnoreCase("Running Repair","Open"));

        return summary;
    }

    // Dashboard 3: Closed Job Card breakdown
    @GetMapping("/closed-summary")
    public Map<String,Object> getClosedSummary(){

        Map<String,Object> summary = new HashMap<>();

        summary.put("totalClosedJobCards", jobCardRepository.countByStatusIgnoreCase("Closed"));
        summary.put("amcClosedJobCards", jobCardRepository.countByServiceTypeContainingIgnoreCaseAndStatusIgnoreCase("AMC","Closed"));
        summary.put("warrantyClosedJobCards", jobCardRepository.countByServiceTypeIgnoreCaseAndStatusIgnoreCase("Warranty","Closed"));
        summary.put("paidClosedJobCards", jobCardRepository.countByServiceTypeIgnoreCaseAndStatusIgnoreCase("Paid","Closed"));

        return summary;
    }
 // Dashboard 4: Branch Performance
    @GetMapping("/branch-performance")
    public List<Map<String, Object>> getBranchPerformance() {

        List<Object[]> results = jobCardRepository.countJobCardsByBranch();
        List<Map<String, Object>> response = new ArrayList<>();

        for (Object[] row : results) {

            Map<String, Object> entry = new HashMap<>();

            entry.put("branch", row[0]);
            entry.put("totalJobCards", row[1]);

            response.add(entry);
        }

        return response;
    }


    // Dashboard 5: Warranty Analysis
    @GetMapping("/warranty-summary")
    public Map<String, Object> getWarrantySummary() {

        Map<String, Object> summary = new HashMap<>();

        long totalWarranty = warrantyClaimRepository.count();

        long open = warrantyClaimRepository.countByClaimStatusIgnoreCase("Open");
        long submitted = warrantyClaimRepository.countByClaimStatusIgnoreCase("Submitted");
        long approved = warrantyClaimRepository.countByClaimStatusIgnoreCase("Approved");
        long rejected = warrantyClaimRepository.countByClaimStatusIgnoreCase("Rejected");
        long settled = warrantyClaimRepository.countByClaimStatusIgnoreCase("Settled");
        long pending = warrantyClaimRepository.countByClaimStatusIgnoreCase("Pending");


        Double totalClaimAmount = warrantyClaimRepository.sumClaimAmount();
        Double approvedAmount = warrantyClaimRepository.sumApprovedAmount();
        Double settledAmount = warrantyClaimRepository.sumSettledAmount();


        summary.put("totalWarrantyJobCards", totalWarranty);
        summary.put("openClaims", open);
        summary.put("submittedClaims", submitted);
        summary.put("approvedClaims", approved);
        summary.put("rejectedClaims", rejected);
        summary.put("settledClaims", settled);
        summary.put("pendingClaims", pending);

        summary.put("totalClaimAmount",
                totalClaimAmount != null ? totalClaimAmount : 0);

        summary.put("approvedAmount",
                approvedAmount != null ? approvedAmount : 0);

        summary.put("settledAmount",
                settledAmount != null ? settledAmount : 0);


        return summary;
    }


    // Dashboard 9: Drill Down Open Job Cards
    @GetMapping("/open-jobcards")
    public List<JobCard> getOpenJobCards() {

        return jobCardRepository.findByStatusIgnoreCase("Open");
    }


    // Dashboard 10: Drill Down Closed Job Cards
    @GetMapping("/closed-jobcards")
    public List<JobCard> getClosedJobCards() {

        return jobCardRepository.findByStatusIgnoreCase("Closed");
    }


    @GetMapping("/cancelled-jobcards")
    public List<JobCard> getCancelledJobCards() {
        return jobCardRepository.findByStatusIgnoreCase("Cancelled");
    }

    // Dashboard 11: Drill Down "Other" Job Cards - see
    // JobCardRepository.findOtherStatusJobCards()'s own comment.
    @GetMapping("/other-jobcards")
    public List<JobCard> getOtherJobCards() {
        return jobCardRepository.findOtherStatusJobCards();
    }
    
    @GetMapping("/warranty-detail")
    public List<WarrantyClaim> getWarrantyDetail(
            @RequestParam(required = false) List<String> claimStatuses,
            @RequestParam(required = false) List<String> branches){

        return warrantyClaimRepository.findFiltered(lowerAll(branches), lowerAll(claimStatuses));
    }
 // Dashboard 7: AMC Analysis
    @GetMapping("/amc-summary")
    public Map<String,Object> getAmcSummary(){

        Map<String,Object> summary = new HashMap<>();

        // "AMC" alone used to miss real "FMS - TM" job cards (21 of them) and
        // their 32 associated warranty claims (₹4,43,340) - see
        // audit_findings.md High #21. Widened to match either keyword,
        // consistent with how the rest of the app already treats FMS as part
        // of the AMC business category (Job Card Invoices'/Spare
        // Consumption's own AMC billing groups).
        summary.put(
                "totalAmcJobCards",
                jobCardRepository.countByServiceTypeContainingEitherIgnoreCase("AMC","FMS")
        );

        summary.put(
                "openAmc",
                jobCardRepository.countByServiceTypeContainingEitherIgnoreCaseAndStatusIgnoreCase("AMC","FMS","Open")
        );

        summary.put(
                "closedAmc",
                jobCardRepository.countByServiceTypeContainingEitherIgnoreCaseAndStatusIgnoreCase("AMC","FMS","Closed")
        );

        summary.put(
                "submittedAmcClaims",
                warrantyClaimRepository.countByServiceTypeEitherAndClaimStatus("AMC","FMS","Submitted")
        );

        summary.put(
                "settledAmcClaims",
                warrantyClaimRepository.countByServiceTypeEitherAndClaimStatus("AMC","FMS","Settled")
        );

        Double amount = warrantyClaimRepository.sumClaimAmountByServiceTypeEither("AMC","FMS");

        summary.put(
                "totalAmcAmount",
                amount != null ? amount : 0
        );

        Double settled = warrantyClaimRepository.sumSettledAmountByServiceTypeEither("AMC","FMS");

        summary.put(
                "settledAmount",
                settled != null ? settled : 0
        );

        return summary;
    }

 // Dashboard 8: Pending Amount Analysis
    @GetMapping("/pending-amount-summary")
    public Map<String,Object> getPendingAmountSummary(){

        Map<String,Object> summary = new HashMap<>();

        // Uses the same "not fully settled" per-row predicate as
        // findNotFullySettled()/findNotFullySettledByServiceType() (the
        // queries backing this section's own drill-down) instead of a blunt
        // SUM(claimAmount)-SUM(settledAmount) across every row - the old
        // grand-total subtraction went multi-crore negative because plenty
        // of claims are settled for more than their claim amount, and those
        // over-settlements aren't "pending" at all. See audit_findings.md
        // Critical #4.
        Double amcPending = warrantyClaimRepository.sumPendingAmountByServiceType("AMC");
        double pendingAmc = amcPending != null ? amcPending : 0;

        summary.put("pendingAmcAmount", pendingAmc);

        Double warrantyPending = warrantyClaimRepository.sumPendingAmount();
        double pendingWarranty = warrantyPending != null ? warrantyPending : 0;

        summary.put(
                "pendingWarrantyAmount",
                pendingWarranty
        );


        // "Pending" here means not yet Paid out - Warranty/AMC billed lines that
        // are still owed, excluding lines already marked Billing Type = Paid.
        Double invoice =
                spareConsumptionRepository.sumPendingTotalInvoiceAmount();


        // Always exactly 0 - see sumPendingLabourAmount()'s own comment
        // (audit_findings.md Medium #34) for why that's a genuine structural
        // fact about this data, not a bug.
        Double labour =
                spareConsumptionRepository.sumPendingLabourAmount();


        Double spare =
                spareConsumptionRepository.sumPendingSpareAmount();



        summary.put(
                "pendingInvoiceAmount",
                invoice != null ? invoice : 0
        );


        summary.put(
                "pendingLabourAmount",
                labour != null ? labour : 0
        );


        summary.put(
                "pendingSpareAmount",
                spare != null ? spare : 0
        );

        // These 5 tiles are NOT mutually exclusive slices of one total, even
        // though the section used to present them side-by-side as if they
        // were: "AMC" is a subset of the rows already summed into "Warranty"
        // (every AMC-linked claim is also a warranty claim, counted in both),
        // and "Invoice" already includes "Labour" + "Spare" (it's the total
        // invoiced amount those two are line items of, plus other charges/tax
        // - see audit_findings.md High #22's own SQL check: Invoice exceeds
        // Labour+Spare by a real ~₹1.58 crore that isn't double-counting,
        // just the portion of Invoice that isn't Labour or Spare). Naively
        // summing all 5 tiles overstates the real outstanding total by
        // roughly the Spare (and AMC) figures a second time.
        //
        // Warranty (already AMC-inclusive) and Invoice (already Labour+Spare-
        // inclusive) ARE genuinely independent of each other though - they're
        // different tables (warranty_claim vs spare_consumption) tracking
        // different kinds of obligation - so their sum is a real, correct,
        // non-double-counted total, unlike summing all 5 tiles would be.
        summary.put("totalPendingAmount", pendingWarranty + (invoice != null ? invoice : 0));

        return summary;
    }

    // ---- Drill-down list endpoints for the click-to-view-data tiles ----

    @GetMapping("/spare-consumption-all")
    public List<com.invenlogic.workshopmis.entity.SpareConsumption> getSpareConsumptionAll() {
        return spareConsumptionRepository.findAll();
    }

    @GetMapping("/spare-consumption-pending")
    public List<com.invenlogic.workshopmis.entity.SpareConsumption> getSpareConsumptionPending() {
        return spareConsumptionRepository.findPending();
    }

    @GetMapping("/invoice-cancel-all")
    public List<com.invenlogic.workshopmis.entity.InvoiceCancel> getInvoiceCancelAll() {
        return invoiceCancelRepository.findAll();
    }

    @GetMapping("/amc-jobcards")
    public List<JobCard> getAmcJobCards(@RequestParam(required = false) List<String> statuses,
                                         @RequestParam(required = false) List<String> branches) {
        return jobCardRepository.findByServiceTypeContainingEitherFiltered("AMC", "FMS", lowerAll(branches), lowerAll(statuses));
    }

    @GetMapping("/amc-claims")
    public List<WarrantyClaim> getAmcClaims(@RequestParam(required = false) List<String> claimStatuses,
                                             @RequestParam(required = false) List<String> branches) {
        return warrantyClaimRepository.findByServiceTypeEitherFiltered("AMC", "FMS", lowerAll(branches), lowerAll(claimStatuses));
    }

    @GetMapping("/pending-warranty-claims")
    public List<WarrantyClaim> getPendingWarrantyClaims(@RequestParam(required = false) String scope) {
        if ("amc".equalsIgnoreCase(scope)) {
            return warrantyClaimRepository.findNotFullySettledByServiceTypeEither("AMC", "FMS");
        }
        return warrantyClaimRepository.findNotFullySettled();
    }

    // Job Card Invoice summary
    @GetMapping("/job-card-invoice-summary")
    public Map<String, Object> getJobCardInvoiceSummary() {

        Map<String, Object> summary = new HashMap<>();

        summary.put("totalInvoices", jobCardInvoiceRepository.count());
        // The "Invoices" stat chip used to show totalInvoices (every stored
        // record, whether or not it ever actually got invoiced) as if it were
        // a count of real invoices - see JobCardInvoiceRepository
        // .countActuallyInvoiced()'s own comment and audit_findings.md
        // Medium #29.
        summary.put("totalActuallyInvoiced", jobCardInvoiceRepository.countActuallyInvoiced());

        Double totalInvoiced = jobCardInvoiceRepository.sumTotalInvoicedAmount();
        Double totalTax = jobCardInvoiceRepository.sumTotalTax();
        Double totalLabour = jobCardInvoiceRepository.sumLabourAmount();
        Double totalSpare = jobCardInvoiceRepository.sumSpareAmount();

        summary.put("totalInvoicedAmount", totalInvoiced != null ? totalInvoiced : 0);
        summary.put("totalTax", totalTax != null ? totalTax : 0);
        summary.put("totalLabourAmount", totalLabour != null ? totalLabour : 0);
        summary.put("totalSpareAmount", totalSpare != null ? totalSpare : 0);

        return summary;
    }

    // OTC (Over-The-Counter sale) summary
    @GetMapping("/otc-summary")
    public Map<String, Object> getOtcSummary() {

        Map<String, Object> summary = new HashMap<>();

        summary.put("totalOrders", otcSaleRepository.count());

        Double orderValue = otcSaleRepository.sumOrderValue();
        Double partsAmount = otcSaleRepository.sumTotalPartsAmount();

        summary.put("totalOrderValue", orderValue != null ? orderValue : 0);
        summary.put("totalPartsAmount", partsAmount != null ? partsAmount : 0);

        List<Map<String, Object>> branchList = new ArrayList<>();
        for (Object[] row : otcSaleRepository.orderValueByBranch()) {
            Map<String, Object> map = new HashMap<>();
            map.put("branch", row[0]);
            map.put("amount", row[1]);
            branchList.add(map);
        }
        summary.put("branchWiseAmount", branchList);

        return summary;
    }

    // Offtake (stock movement) summary
    @GetMapping("/offtake-summary")
    public Map<String, Object> getOfftakeSummary() {

        Map<String, Object> summary = new HashMap<>();

        summary.put("totalRecords", offtakeRepository.count());

        Double invoiceAmount = offtakeRepository.sumTotalInvoiceAmount();
        Double taxAmount = offtakeRepository.sumTotalTaxAmount();

        summary.put("totalInvoiceAmount", invoiceAmount != null ? invoiceAmount : 0);
        summary.put("totalTaxAmount", taxAmount != null ? taxAmount : 0);

        List<Map<String, Object>> warehouseList = new ArrayList<>();
        for (Object[] row : offtakeRepository.totalAmountByWarehouse()) {
            Map<String, Object> map = new HashMap<>();
            map.put("warehouse", row[0]);
            map.put("amount", row[1]);
            warehouseList.add(map);
        }
        summary.put("warehouseWiseAmount", warehouseList);

        return summary;
    }

}
