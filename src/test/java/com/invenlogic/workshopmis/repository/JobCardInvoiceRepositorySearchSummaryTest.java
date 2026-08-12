package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md Critical #9: verifies the new
 * searchSummary()/searchSummaryNoDateFilter()/searchSummaryWithDateFilter()
 * queries backing /api/job-card-invoice/search-summary return sane totals
 * AND don't hit the "could not determine data type of parameter"
 * Postgres/pgjdbc bug already documented on search()'s own date-filter
 * dispatch (and separately still open as Critical #10 for a different
 * endpoint) - exercises fromDate-only, toDate-only, both, and neither.
 * Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class JobCardInvoiceRepositorySearchSummaryTest {

    @Autowired
    private JobCardInvoiceRepository repo;

    @Test
    void noFilterMatchesKnownTotal() {
        Object[] row = repo.searchSummary(null, null, null, null, null, null, null);
        long count = ((Number) row[0]).longValue();
        double sum = ((Number) row[1]).doubleValue();

        assertEquals(repo.count(), count);
        Double expectedSum = repo.sumTotalInvoicedAmount();
        assertEquals(expectedSum != null ? expectedSum : 0.0, sum, 0.01);
    }

    @Test
    void dateFilterVariantsDoNotThrow() {
        assertDoesNotThrow(() -> repo.searchSummary(null, null, null, null,
                LocalDate.of(2026, 1, 1), null, null));
        assertDoesNotThrow(() -> repo.searchSummary(null, null, null, null,
                null, LocalDate.of(2026, 12, 31), null));
        assertDoesNotThrow(() -> repo.searchSummary(null, null, null, null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), null));
    }

    @Test
    void branchFilterNarrowsBelowTotal() {
        Object[] all = repo.searchSummary(null, null, null, null, null, null, null);
        Object[] indoreOnly = repo.searchSummary(null, List.of("indore"), null, null, null, null, null);

        long allCount = ((Number) all[0]).longValue();
        long indoreCount = ((Number) indoreOnly[0]).longValue();

        assertTrue(indoreCount > 0);
        assertTrue(indoreCount <= allCount);
    }
}
