package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.WarrantyClaimDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.WarrantyClaimChangeLog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for the new Status filter added to Claim History &amp;
 * Discrepancies (both tabs): getDistinctClaimStatusValues() must return real,
 * non-hardcoded values, and searchHistory()/findFlaggedDiscrepancies() must
 * narrow correctly to rows whose old OR new claimStatus matches - reconciled
 * against an independent in-test recomputation, not just self-consistency.
 * Read-only against the real database - no data is mutated.
 */
@SpringBootTest
class WarrantyClaimHistoryStatusFilterTest {

    @Autowired
    private WarrantyClaimHistoryService service;

    @Test
    void distinctStatusValuesAreRealAndNonEmpty() {
        List<String> statuses = service.getDistinctClaimStatusValues();
        assertFalse(statuses.isEmpty(), "Must return real distinct statuses, not an empty/hardcoded list");
        assertTrue(statuses.stream().noneMatch(s -> s == null || s.isBlank()),
                "No blank/null entries - every value must be a real, displayable status");
        // No duplicates (case-insensitive) - a status seen with different
        // casing across uploads must still collapse to one dropdown entry.
        long distinctCaseInsensitive = statuses.stream().map(String::toLowerCase).distinct().count();
        assertEquals(statuses.size(), distinctCaseInsensitive, "No two entries may differ only by casing");
    }

    @Test
    void searchHistoryWithStatusFilterMatchesOnlyRowsWithThatOldOrNewStatus() {
        List<String> statuses = service.getDistinctClaimStatusValues();
        assertTrue(statuses.size() > 0, "Precondition: at least one real status must exist to test with");
        String testStatus = statuses.get(0);

        List<WarrantyClaimChangeLog> unfiltered = service.searchHistory(null, null, null, null);
        List<WarrantyClaimChangeLog> filtered = service.searchHistory(null, null, null, testStatus);

        assertFalse(filtered.isEmpty(), "The chosen status came FROM the real data, so at least one row must match");
        assertTrue(filtered.size() <= unfiltered.size(), "Filtering can never return more rows than unfiltered");

        // Independent recomputation: every filtered row's field must be
        // claimStatus, and its old/new value must equal testStatus exactly.
        assertTrue(filtered.stream().allMatch(e ->
                "claimStatus".equals(e.getFieldName())
                        && (testStatus.equalsIgnoreCase(e.getOldValue()) || testStatus.equalsIgnoreCase(e.getNewValue()))));

        long manualCount = unfiltered.stream()
                .filter(e -> "claimStatus".equals(e.getFieldName())
                        && (testStatus.equalsIgnoreCase(e.getOldValue()) || testStatus.equalsIgnoreCase(e.getNewValue())))
                .count();
        assertEquals(manualCount, filtered.size(), "Filtered count must match an independent manual recomputation");
    }

    @Test
    void findFlaggedDiscrepanciesWithStatusFilterNarrowsCorrectly() {
        List<WarrantyClaimDiscrepancyDTO> unfiltered = service.findFlaggedDiscrepancies();
        // Pick a status that actually appears among flagged rows' old/new
        // values, if any exist - otherwise this test still confirms an empty
        // filter never grows the result set.
        String testStatus = unfiltered.stream()
                .filter(e -> "claimStatus".equals(e.getFieldName()))
                .map(WarrantyClaimDiscrepancyDTO::getNewValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);

        if (testStatus == null) {
            List<WarrantyClaimDiscrepancyDTO> filtered = service.findFlaggedDiscrepancies("SomeStatusThatCannotExist");
            assertTrue(filtered.isEmpty(), "Filtering by a status with no flagged rows must return nothing");
            return;
        }

        List<WarrantyClaimDiscrepancyDTO> filtered = service.findFlaggedDiscrepancies(testStatus);
        assertFalse(filtered.isEmpty());
        assertTrue(filtered.size() <= unfiltered.size());
        assertTrue(filtered.stream().allMatch(e ->
                "claimStatus".equals(e.getFieldName())
                        && (testStatus.equalsIgnoreCase(e.getOldValue()) || testStatus.equalsIgnoreCase(e.getNewValue()))));

        long manualCount = unfiltered.stream()
                .filter(e -> "claimStatus".equals(e.getFieldName())
                        && (testStatus.equalsIgnoreCase(e.getOldValue()) || testStatus.equalsIgnoreCase(e.getNewValue())))
                .count();
        assertEquals(manualCount, filtered.size());
    }

    @Test
    void noArgFlaggedDiscrepanciesOverloadStillReturnsTheTrueUnfilteredTotal() {
        // The Overview badge relies on this exact no-arg call always
        // reflecting the true total regardless of whatever status filter is
        // active on the Claim History screen itself.
        List<WarrantyClaimDiscrepancyDTO> viaNoArg = service.findFlaggedDiscrepancies();
        List<WarrantyClaimDiscrepancyDTO> viaNullStatus = service.findFlaggedDiscrepancies(null);
        assertEquals(viaNoArg.size(), viaNullStatus.size());
    }
}
