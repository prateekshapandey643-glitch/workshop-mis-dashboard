package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.entity.JobCardInvoice;
import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.entity.ServiceAdvisor;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.WarrantyClaim;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import com.invenlogic.workshopmis.repository.ServiceAdvisorRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// One-time maintenance endpoint. Earlier in this project's history, the branch
// code segment of a JC/Order Number ("<prefix>-<dealer>-<branch code>-<year>-<seq>")
// was parsed from the wrong position (parts[1], the constant dealer code,
// instead of parts[2], the real branch code) in every upload service's own
// deriveBranch() helper. That was fixed at the source, but any row that was
// already sitting in the database from before the fix still has branch either
// null/blank, OR - worse - stuck at the raw untranslated code itself (e.g.
// "ShrBsr", the constant dealer code) instead of the friendly city name. Both
// cases silently break every Location filter (Report Builder, Spare
// Consumption, OTC, Offtake, etc): null rows disappear from the list, and
// "ShrBsr" rows show up as their own bogus fake "location". Re-uploading the
// same Excel file again would also fix this (the upsert-diff logic updates
// branch once it's non-null/blank), but this endpoint does it in one click
// without needing the original files. Safe to call more than once - it only
// ever overwrites a row when a real branch can actually be re-derived from
// its JC/Order Number.
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final SpareConsumptionRepository spareConsumptionRepository;
    private final OtcSaleRepository otcSaleRepository;
    private final OfftakeRepository offtakeRepository;
    private final WarrantyClaimRepository warrantyClaimRepository;
    private final JobCardRepository jobCardRepository;
    private final JobCardInvoiceRepository jobCardInvoiceRepository;
    private final ServiceAdvisorRepository serviceAdvisorRepository;

    public AdminController(SpareConsumptionRepository spareConsumptionRepository,
                            OtcSaleRepository otcSaleRepository,
                            OfftakeRepository offtakeRepository,
                            WarrantyClaimRepository warrantyClaimRepository,
                            JobCardRepository jobCardRepository,
                            JobCardInvoiceRepository jobCardInvoiceRepository,
                            ServiceAdvisorRepository serviceAdvisorRepository) {
        this.spareConsumptionRepository = spareConsumptionRepository;
        this.otcSaleRepository = otcSaleRepository;
        this.offtakeRepository = offtakeRepository;
        this.warrantyClaimRepository = warrantyClaimRepository;
        this.jobCardRepository = jobCardRepository;
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
        this.serviceAdvisorRepository = serviceAdvisorRepository;
    }

    @GetMapping("/backfill-branches")
    public Map<String, Object> backfillBranches() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("spareConsumption", fixSpareConsumption());
        result.put("otcSale", fixOtc());
        result.put("offtake", fixOfftake());
        result.put("warrantyClaim", fixWarranty());
        result.put("jobCard", fixJobCard());
        result.put("jobCardInvoice", fixJobCardInvoice());
        return result;
    }

    // Separate one-time maintenance endpoint (different bug, different fix) -
    // ServiceAdvisor.location is the only Location field in this app that
    // isn't normalized at import (see ServiceAdvisorExcelService's own
    // comment), so the source export's ALL CAPS values ("INDORE") sat in the
    // DB inconsistent with the Title Case every other Location filter uses
    // ("Indore"). That's fixed at the source now (import + manual add/edit);
    // this backfills rows that were already in the DB before the fix. Safe
    // to call more than once - toTitleCase() is idempotent, so an
    // already-correct row is simply left unchanged (not counted as "fixed").
    @GetMapping("/backfill-advisor-locations")
    public Map<String, Object> backfillAdvisorLocations() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serviceAdvisor", fixServiceAdvisorLocation());
        return result;
    }

    private int fixServiceAdvisorLocation() {
        List<ServiceAdvisor> rows = serviceAdvisorRepository.findAll();
        int fixed = 0;
        for (ServiceAdvisor r : rows) {
            String normalized = TsvUtils.toTitleCase(r.getLocation());
            if (normalized != null && !normalized.equals(r.getLocation())) {
                r.setLocation(normalized);
                fixed++;
            }
        }
        serviceAdvisorRepository.saveAll(rows);
        return fixed;
    }

    private int fixSpareConsumption() {
        List<SpareConsumption> rows = spareConsumptionRepository.findAll();
        int fixed = 0;
        for (SpareConsumption r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String key = (r.getJcNumber() != null && !r.getJcNumber().isBlank()) ? r.getJcNumber() : r.getOrderNumber();
            String branch = TsvUtils.deriveBranchFromKey(key);
            // Falls back to the invoice number's own branch encoding when the
            // JC/Order Number can't yield one (blank, or the literal
            // placeholder "Unspecified" instead of a real key) - this is why
            // Spare Consumption specifically has ~40% null-branch rows that
            // this backfill previously couldn't touch at all. See
            // audit_findings.md Critical #11.
            if (branch == null) {
                branch = TsvUtils.deriveBranchFromSpareInvoiceNumber(r.getInvoiceNumber());
            }
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        spareConsumptionRepository.saveAll(rows);
        return fixed;
    }

    private int fixOtc() {
        List<OtcSale> rows = otcSaleRepository.findAll();
        int fixed = 0;
        for (OtcSale r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String branch = TsvUtils.deriveBranchFromKey(r.getOrderNumber());
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        otcSaleRepository.saveAll(rows);
        return fixed;
    }

    private int fixOfftake() {
        List<Offtake> rows = offtakeRepository.findAll();
        int fixed = 0;
        for (Offtake r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String branch = TsvUtils.deriveBranchFromKey(r.getOrderNumber());
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        offtakeRepository.saveAll(rows);
        return fixed;
    }

    private int fixWarranty() {
        List<WarrantyClaim> rows = warrantyClaimRepository.findAll();
        int fixed = 0;
        for (WarrantyClaim r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String branch = TsvUtils.deriveBranchFromKey(r.getJcNumber());
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        warrantyClaimRepository.saveAll(rows);
        return fixed;
    }

    private int fixJobCard() {
        List<JobCard> rows = jobCardRepository.findAll();
        int fixed = 0;
        for (JobCard r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String branch = TsvUtils.deriveBranchFromKey(r.getJcNumber());
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        jobCardRepository.saveAll(rows);
        return fixed;
    }

    private int fixJobCardInvoice() {
        List<JobCardInvoice> rows = jobCardInvoiceRepository.findAll();
        int fixed = 0;
        for (JobCardInvoice r : rows) {
            if (!TsvUtils.isBadBranchValue(r.getBranch())) continue;
            String branch = TsvUtils.deriveBranchFromKey(r.getJcNumber());
            if (branch != null && !branch.equals(r.getBranch())) {
                r.setBranch(branch);
                fixed++;
            }
        }
        jobCardInvoiceRepository.saveAll(rows);
        return fixed;
    }
}
