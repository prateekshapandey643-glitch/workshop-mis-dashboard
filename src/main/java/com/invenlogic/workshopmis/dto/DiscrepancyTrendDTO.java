package com.invenlogic.workshopmis.dto;

import java.util.List;

// Powers the "Discrepancy Trend" panel on the Overview/Upload landing page -
// GET <entity's apiBase>/trend (leadership review ask, 2026-08-07). Scoped to
// one trailing window (default last 6 calendar months, capped at 24) for
// both the monthly bucket chart and the branch breakdown, so the two always
// describe the same slice of data rather than silently disagreeing. See
// WarrantyClaimHistoryService.getDiscrepancyTrend() /
// SpareConsumptionHistoryService.getDiscrepancyTrend() for how this is built,
// and DiscrepancyTrendUtil for the bucketing logic both call into.
public class DiscrepancyTrendDTO {

    private int months;
    private long totalInRange;
    private List<TrendPointDTO> monthly;
    private List<BranchDiscrepancyCountDTO> byBranch;

    public DiscrepancyTrendDTO() {
    }

    public DiscrepancyTrendDTO(int months, long totalInRange, List<TrendPointDTO> monthly, List<BranchDiscrepancyCountDTO> byBranch) {
        this.months = months;
        this.totalInRange = totalInRange;
        this.monthly = monthly;
        this.byBranch = byBranch;
    }

    public int getMonths() {
        return months;
    }

    public void setMonths(int months) {
        this.months = months;
    }

    public long getTotalInRange() {
        return totalInRange;
    }

    public void setTotalInRange(long totalInRange) {
        this.totalInRange = totalInRange;
    }

    public List<TrendPointDTO> getMonthly() {
        return monthly;
    }

    public void setMonthly(List<TrendPointDTO> monthly) {
        this.monthly = monthly;
    }

    public List<BranchDiscrepancyCountDTO> getByBranch() {
        return byBranch;
    }

    public void setByBranch(List<BranchDiscrepancyCountDTO> byBranch) {
        this.byBranch = byBranch;
    }
}
