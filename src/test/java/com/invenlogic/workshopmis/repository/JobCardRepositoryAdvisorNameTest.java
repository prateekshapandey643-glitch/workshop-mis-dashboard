package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md Medium #28: "Service Advisor
 * Performance" used to group by (and show) only the raw advisor code (e.g.
 * "CJP_2089314"), with no join to the service_advisor master table's real
 * human name at all. countJobCardsByAdvisorWithName() now resolves each
 * code to its real name (falling back to the raw code itself for the one
 * genuinely untracked advisor, rather than dropping the row or showing
 * blank). Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class JobCardRepositoryAdvisorNameTest {

    @Autowired
    private JobCardRepository jobCardRepository;

    @Autowired
    private ServiceAdvisorRepository serviceAdvisorRepository;

    @Test
    void resolvesRealAdvisorNamesAndReconcilesAgainstTheCodeOnlyGrouping() {
        List<Object[]> byCode = jobCardRepository.countJobCardsByAdvisor();
        List<Object[]> withName = jobCardRepository.countJobCardsByAdvisorWithName();

        assertEquals(byCode.size(), withName.size(),
                "Resolving names must not change how many distinct advisor codes are grouped");

        long totalByCode = byCode.stream().mapToLong(r -> (Long) r[1]).sum();
        long totalWithName = withName.stream().mapToLong(r -> (Long) r[2]).sum();
        assertEquals(totalByCode, totalWithName, "Total job card count must reconcile exactly either way");

        // At least one row must actually carry a resolved human name (not
        // just fall back to the raw code every time), proving the join is
        // real and not a no-op.
        boolean anyRealNameResolved = withName.stream().anyMatch(r -> {
            String code = String.valueOf(r[0]);
            String name = String.valueOf(r[1]);
            return !name.equalsIgnoreCase(code);
        });
        assertTrue(anyRealNameResolved, "At least one advisor code must resolve to a real, different human name");

        // No row's resolved name may ever be blank/null - the COALESCE
        // fallback must always produce something displayable.
        assertFalse(withName.stream().anyMatch(r -> r[1] == null || String.valueOf(r[1]).isBlank()),
                "Every row must have a non-blank displayable advisor name (real name or the raw code fallback)");
    }
}
