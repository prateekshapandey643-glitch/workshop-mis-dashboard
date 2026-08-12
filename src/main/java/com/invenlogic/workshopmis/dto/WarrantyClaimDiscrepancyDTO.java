package com.invenlogic.workshopmis.dto;

import java.time.LocalDateTime;

// One flagged discrepancy from WarrantyClaimHistoryService.findFlaggedDiscrepancies() -
// a single suspicious transition (a status regression, or an amount that
// changed after the claim was already Settled, or a settled amount that
// decreased), with a human-readable reason so the frontend doesn't need to
// re-derive the business rule that flagged it.
//
// id + the 4 review fields (added 2026-08-07 for the review workflow) are
// copied straight off the underlying WarrantyClaimChangeLog row this
// discrepancy was derived from - id is what the "Mark Reviewed" action on
// the frontend actually references (PUT .../flagged/{id}/review), since a
// discrepancy has no identity of its own beyond that row.
public class WarrantyClaimDiscrepancyDTO {

    private Long id;
    private String claimNumber;
    private String jcNumber;
    private String fieldName;
    private String oldValue;
    private String newValue;
    private LocalDateTime changedAt;
    private String reason;
    private Boolean isReviewed;
    private String reviewNote;
    private String reviewedBy;
    private LocalDateTime reviewedAt;

    public WarrantyClaimDiscrepancyDTO() {
    }

    public WarrantyClaimDiscrepancyDTO(Long id, String claimNumber, String jcNumber, String fieldName,
                                        String oldValue, String newValue, LocalDateTime changedAt, String reason,
                                        Boolean isReviewed, String reviewNote, String reviewedBy, LocalDateTime reviewedAt) {
        this.id = id;
        this.claimNumber = claimNumber;
        this.jcNumber = jcNumber;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.changedAt = changedAt;
        this.reason = reason;
        this.isReviewed = isReviewed;
        this.reviewNote = reviewNote;
        this.reviewedBy = reviewedBy;
        this.reviewedAt = reviewedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getClaimNumber() {
        return claimNumber;
    }

    public void setClaimNumber(String claimNumber) {
        this.claimNumber = claimNumber;
    }

    public String getJcNumber() {
        return jcNumber;
    }

    public void setJcNumber(String jcNumber) {
        this.jcNumber = jcNumber;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getOldValue() {
        return oldValue;
    }

    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }

    public LocalDateTime getChangedAt() {
        return changedAt;
    }

    public void setChangedAt(LocalDateTime changedAt) {
        this.changedAt = changedAt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Boolean getIsReviewed() {
        return isReviewed;
    }

    public void setIsReviewed(Boolean isReviewed) {
        this.isReviewed = isReviewed;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(String reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }
}
