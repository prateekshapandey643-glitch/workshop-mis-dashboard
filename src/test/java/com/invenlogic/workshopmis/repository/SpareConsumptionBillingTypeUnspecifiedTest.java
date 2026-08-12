package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md Medium #30: billing_type = ''
 * (empty string, not NULL) on 10,633 real rows used to render as a
 * completely blank badge in the Revenue Summary breakdown table, because the
 * old NULL-only fallback ("Unspecified") never caught the empty-string case.
 * countAndAmountByBillingType() must merge NULL/''/whitespace-only into one
 * "Unspecified" group, with the same total row count as the raw table.
 * Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class SpareConsumptionBillingTypeUnspecifiedTest {

    @Autowired
    private SpareConsumptionRepository repo;

    @Test
    void blankAndNullBillingTypeRowsMergeIntoOneUnspecifiedGroup() {
        List<Object[]> breakdown = repo.countAndAmountByBillingType();

        assertFalse(breakdown.stream().anyMatch(r -> r[0] == null || String.valueOf(r[0]).isBlank()),
                "No group label may ever be null/blank - every row must be labeled, including 'Unspecified'");

        long unspecifiedGroups = breakdown.stream().filter(r -> "Unspecified".equals(r[0])).count();
        assertEquals(1, unspecifiedGroups, "NULL and '' must merge into exactly ONE 'Unspecified' group, not two separate rows");

        long unspecifiedCount = breakdown.stream()
                .filter(r -> "Unspecified".equals(r[0]))
                .mapToLong(r -> (Long) r[1])
                .sum();
        long realBlankCount = repo.count() - repo.findAll().stream()
                .filter(s -> s.getBillingType() != null && !s.getBillingType().isBlank())
                .count();
        assertEquals(realBlankCount, unspecifiedCount,
                "The merged 'Unspecified' group's count must match every real NULL/blank billing_type row");

        long totalAcrossGroups = breakdown.stream().mapToLong(r -> (Long) r[1]).sum();
        assertEquals(repo.count(), totalAcrossGroups, "The breakdown's total row count must reconcile against the unfiltered table count");
    }
}
