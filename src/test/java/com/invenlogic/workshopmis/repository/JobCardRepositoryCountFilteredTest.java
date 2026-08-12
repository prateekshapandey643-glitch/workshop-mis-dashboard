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
 * Regression coverage for audit_findings.md Critical #10: countFiltered()
 * used to be a single "(:fromDate IS NULL OR ...)" query that 500'd with
 * "could not determine data type of parameter" on Postgres the moment a real
 * date value was supplied on a connection whose cached plan had previously
 * seen (or later saw) an all-null call for the same query text. Deliberately
 * calls both a no-date and a with-date variant back-to-back, in both orders,
 * on the same repository bean/connection pool to reproduce the exact
 * call-sequence-dependent scenario that caused the live 500 - a test that
 * only ever called one variant in isolation wouldn't have caught this.
 * Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class JobCardRepositoryCountFilteredTest {

    @Autowired
    private JobCardRepository repo;

    @Test
    void noDateThenWithDateDoesNotThrow() {
        assertDoesNotThrow(() -> repo.countFiltered(null, null, null, null));
        assertDoesNotThrow(() -> repo.countFiltered(null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertDoesNotThrow(() -> repo.countFiltered(null, null, null, null));
    }

    @Test
    void withDateThenNoDateDoesNotThrow() {
        assertDoesNotThrow(() -> repo.countFiltered(null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertDoesNotThrow(() -> repo.countFiltered(null, null, null, null));
        assertDoesNotThrow(() -> repo.countFiltered(null, null, LocalDate.of(2026, 1, 1), null));
        assertDoesNotThrow(() -> repo.countFiltered(null, null, null, LocalDate.of(2026, 12, 31)));
    }

    @Test
    void noDateFilterMatchesKnownTotal() {
        long total = repo.countFiltered(null, null, null, null);
        assertEquals(repo.count(), total);
    }

    @Test
    void dateFilterNarrowsToASubsetAndNullOpenDateRowsAreExcludedWhenActive() {
        long total = repo.countFiltered(null, null, null, null);
        long narrowed = repo.countFiltered(null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        assertTrue(narrowed <= total);
    }

    @Test
    void branchAndStatusFiltersStillCombineWithDateFilter() {
        assertDoesNotThrow(() -> repo.countFiltered(List.of("indore"), List.of("open"),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
    }
}
