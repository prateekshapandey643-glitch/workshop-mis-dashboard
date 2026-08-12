package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md Critical #12: verifies the new
 * searchSummary() query backing /api/spare-consumption/search-summary
 * returns the true count + total amount for the whole matching set (this
 * table has 140,278 rows), not just one page of it. Read-only against the
 * real database - no data is mutated.
 */
@SpringBootTest
class SpareConsumptionRepositorySearchSummaryTest {

    @Autowired
    private SpareConsumptionRepository repo;

    @Test
    void noFilterMatchesKnownTotal() {
        Object[] row = repo.searchSummary(null, null, null).get(0);
        long count = ((Number) row[0]).longValue();
        double sum = ((Number) row[1]).doubleValue();

        assertEquals(repo.count(), count);
        Double expectedSum = repo.sumTotalInvoiceAmount();
        assertEquals(expectedSum != null ? expectedSum : 0.0, sum, 0.01);
    }

    @Test
    void branchFilterNarrowsBelowTotal() {
        Object[] all = repo.searchSummary(null, null, null).get(0);
        Object[] indoreOnly = repo.searchSummary(null, null, List.of("indore")).get(0);

        long allCount = ((Number) all[0]).longValue();
        long indoreCount = ((Number) indoreOnly[0]).longValue();

        assertTrue(indoreCount > 0);
        assertTrue(indoreCount <= allCount);
    }
}
