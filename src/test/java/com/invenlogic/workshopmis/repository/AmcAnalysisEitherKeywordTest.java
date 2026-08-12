package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.entity.WarrantyClaim;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md High #21: AMC Analysis's own
 * queries used to check ONLY "%AMC%", silently missing real "FMS - TM" job
 * cards (21 of them) and their associated warranty claims (32 claims,
 * ₹4,43,340) - a keyword definition stale versus the rest of the app, which
 * already treats FMS as part of the AMC business category elsewhere (Job
 * Card Invoices'/Spare Consumption's own AMC billing groups). Read-only
 * against the real database - no data is mutated.
 */
@SpringBootTest
class AmcAnalysisEitherKeywordTest {

    @Autowired
    private JobCardRepository jobCardRepository;

    @Autowired
    private WarrantyClaimRepository warrantyClaimRepository;

    @Test
    void jobCardEitherCountIncludesTheRealFmsRows() {
        long amcOnly = jobCardRepository.countByServiceTypeContainingIgnoreCase("AMC");
        long amcOrFms = jobCardRepository.countByServiceTypeContainingEitherIgnoreCase("AMC", "FMS");

        assertEquals(21, amcOrFms - amcOnly,
                "Widening to AMC-or-FMS must pick up exactly the 21 real 'FMS - TM' job cards the audit found");

        List<JobCard> filtered = jobCardRepository.findByServiceTypeContainingEitherFiltered("AMC", "FMS", null, null);
        assertEquals(amcOrFms, filtered.size(),
                "The filtered drill-down list must reconcile exactly against the either-count");
        assertTrue(filtered.stream().anyMatch(j -> j.getServiceType() != null && j.getServiceType().toLowerCase().contains("fms")),
                "The widened drill-down must actually include an FMS row, not just count it");
    }

    @Test
    void warrantyClaimEitherQueriesReconcileAgainstTheRealFmsGap() {
        Double amcOnlyAmount = warrantyClaimRepository.sumClaimAmountByServiceType("AMC");
        Double amcOrFmsAmount = warrantyClaimRepository.sumClaimAmountByServiceTypeEither("AMC", "FMS");
        double gap = (amcOrFmsAmount != null ? amcOrFmsAmount : 0) - (amcOnlyAmount != null ? amcOnlyAmount : 0);

        assertEquals(443340.0, gap, 0.01,
                "The AMC-or-FMS claim amount must exceed the AMC-only amount by exactly the audit's ₹4,43,340 FMS gap");

        List<WarrantyClaim> filtered = warrantyClaimRepository.findByServiceTypeEitherFiltered("AMC", "FMS", null, null);
        assertEquals(32, filtered.size() - warrantyClaimRepository.findByServiceTypeFiltered("AMC", null, null).size(),
                "Widening to AMC-or-FMS must pick up exactly the 32 real warranty claims the audit found");
    }
}
