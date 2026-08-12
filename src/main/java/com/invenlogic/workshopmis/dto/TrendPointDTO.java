package com.invenlogic.workshopmis.dto;

// One point on the "Discrepancy Trend" chart (Claim History Overview panel) -
// the count of flagged discrepancies detected in one calendar month. Built by
// DiscrepancyTrendUtil.monthlyBuckets(), shared by both
// WarrantyClaimHistoryService and SpareConsumptionHistoryService - see
// DiscrepancyTrendDTO for how this combines with the branch breakdown.
public class TrendPointDTO {

    private String period; // "2026-03" - sortable/stable key
    private String label;  // "Mar 2026" - display text
    private long count;

    public TrendPointDTO() {
    }

    public TrendPointDTO(String period, String label, long count) {
        this.period = period;
        this.label = label;
        this.count = count;
    }

    public String getPeriod() {
        return period;
    }

    public void setPeriod(String period) {
        this.period = period;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public long getCount() {
        return count;
    }

    public void setCount(long count) {
        this.count = count;
    }
}
