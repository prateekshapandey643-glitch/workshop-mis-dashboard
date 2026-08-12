package com.invenlogic.workshopmis.dto;

// One row of the "Discrepancy Trend" panel's by-branch breakdown - see
// TrendPointDTO for the monthly counterpart this is paired with.
public class BranchDiscrepancyCountDTO {

    private String branch;
    private long count;

    public BranchDiscrepancyCountDTO() {
    }

    public BranchDiscrepancyCountDTO(String branch, long count) {
        this.branch = branch;
        this.count = count;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public long getCount() {
        return count;
    }

    public void setCount(long count) {
        this.count = count;
    }
}
