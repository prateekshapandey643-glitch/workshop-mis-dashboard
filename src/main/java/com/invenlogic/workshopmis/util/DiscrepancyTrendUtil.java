package com.invenlogic.workshopmis.util;

import com.invenlogic.workshopmis.dto.BranchDiscrepancyCountDTO;
import com.invenlogic.workshopmis.dto.TrendPointDTO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Shared bucketing logic behind the "Discrepancy Trend" panel
// (WarrantyClaimHistoryService.getDiscrepancyTrend() /
// SpareConsumptionHistoryService.getDiscrepancyTrend()) - both services
// collect their own flagged-discrepancy timestamps and branch labels (branch
// derivation differs per entity, see TsvUtils), then hand them here for the
// two mechanical steps that don't differ: bucketing timestamps into calendar
// months, and turning a branch->count map into a count-descending list.
public class DiscrepancyTrendUtil {

    private DiscrepancyTrendUtil() {
    }

    /**
     * Buckets every timestamp into its calendar month, over the trailing
     * `months` calendar months ending with the current month (oldest first).
     * A month with zero matching timestamps still gets an explicit
     * zero-count entry - a real "nothing happened this month" reads the same
     * as every other bar on the chart, rather than the bar being silently
     * absent and misread as missing data.
     */
    public static List<TrendPointDTO> monthlyBuckets(List<LocalDateTime> changedAtValues, int months) {
        LocalDate startOfCurrentMonth = LocalDate.now().withDayOfMonth(1);

        List<String> periodsOldestFirst = new ArrayList<>();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (int i = months - 1; i >= 0; i--) {
            String period = startOfCurrentMonth.minusMonths(i).toString().substring(0, 7); // "2026-03"
            periodsOldestFirst.add(period);
            counts.put(period, 0L);
        }

        for (LocalDateTime changedAt : changedAtValues) {
            if (changedAt == null) continue;
            String period = changedAt.toLocalDate().toString().substring(0, 7);
            counts.computeIfPresent(period, (k, v) -> v + 1);
        }

        List<TrendPointDTO> points = new ArrayList<>();
        for (String period : periodsOldestFirst) {
            LocalDate month = LocalDate.parse(period + "-01");
            String display = month.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + month.getYear();
            points.add(new TrendPointDTO(period, display, counts.get(period)));
        }
        return points;
    }

    /** Turns a branch->count map into a count-descending list for the chart. */
    public static List<BranchDiscrepancyCountDTO> toSortedBranchCounts(Map<String, Long> branchCounts) {
        List<BranchDiscrepancyCountDTO> result = new ArrayList<>();
        branchCounts.forEach((branch, count) -> result.add(new BranchDiscrepancyCountDTO(branch, count)));
        result.sort((a, b) -> Long.compare(b.getCount(), a.getCount()));
        return result;
    }
}
