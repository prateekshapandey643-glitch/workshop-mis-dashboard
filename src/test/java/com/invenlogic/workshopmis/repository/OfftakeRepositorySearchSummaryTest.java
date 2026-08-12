package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Regression coverage for audit_findings.md High #25: Offtake's results
 * table/footer used to be hardcoded to size=1000 with no pagination UI at
 * all, silently showing only 1,000 of 1,942 real rows (52%) and summing only
 * that same capped page for the footer total. searchSummary() now backs an
 * honest "Showing X of Y" footer, computed independently of whatever page is
 * on screen - this confirms it reconciles exactly against the unfiltered
 * count()/sum() and against the same total_invoice_amount summed manually.
 * Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class OfftakeRepositorySearchSummaryTest {

    @Autowired
    private OfftakeRepository repo;

    @Test
    void searchSummaryWithNoFiltersReconcilesExactlyAgainstUnfilteredTotals() {
        long realCount = repo.count();
        double realSum = repo.findAll().stream()
                .mapToDouble(o -> o.getTotalInvoiceAmount() != null ? o.getTotalInvoiceAmount() : 0)
                .sum();

        Object[] row = repo.searchSummary(null, null, null);
        long summaryCount = ((Number) row[0]).longValue();
        double summarySum = ((Number) row[1]).doubleValue();

        assertEquals(realCount, summaryCount, "searchSummary()'s count must match the real unfiltered row count");
        assertEquals(realSum, summarySum, 0.01, "searchSummary()'s sum must match a manual recomputation across every row");
    }
}
