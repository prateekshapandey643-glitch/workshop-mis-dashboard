package com.invenlogic.workshopmis.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md Medium #29: the Job Card
 * Invoices "Invoices" stat chip used to show count() (every stored record,
 * whether or not it ever actually got invoiced) - 81% of the real 26,383
 * rows have neither invoice_date nor invoice_number set, so that headline
 * was misleading given the section's own title. countActuallyInvoiced() must
 * be strictly less than the raw total, and must reconcile exactly against an
 * independent per-row recomputation. Read-only against the real database -
 * no data is mutated.
 */
@SpringBootTest
class JobCardInvoiceRepositoryActuallyInvoicedTest {

    @Autowired
    private JobCardInvoiceRepository repo;

    @Test
    void actuallyInvoicedCountReconcilesAgainstManualRowScan() {
        long total = repo.count();
        long actuallyInvoiced = repo.countActuallyInvoiced();

        long manualCount = repo.findAll().stream()
                .filter(i -> i.getInvoiceDate() != null
                        || (i.getInvoiceNumber() != null && !i.getInvoiceNumber().isBlank()))
                .count();

        assertEquals(manualCount, actuallyInvoiced,
                "countActuallyInvoiced() must match an independent per-row recomputation");
        assertTrue(actuallyInvoiced < total,
                "The real invoiced count must be strictly less than the raw total, reflecting the real 81% gap");
    }
}
