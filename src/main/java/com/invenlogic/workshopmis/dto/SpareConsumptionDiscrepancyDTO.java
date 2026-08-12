package com.invenlogic.workshopmis.dto;

import java.time.LocalDateTime;

// One flagged discrepancy from SpareConsumptionHistoryService.findFlaggedDiscrepancies() -
// a single suspicious transition (an invoiceStatus regression, or a
// Rate/Sold Qty/Value that decreased between two uploads), with a
// human-readable reason so the frontend doesn't need to re-derive the
// business rule that flagged it. Mirrors WarrantyClaimDiscrepancyDTO,
// including the id + review fields (see that class's own comment).
public class SpareConsumptionDiscrepancyDTO {

    private Long id;
    private String invoiceNumber;
    private String orderNumber;
    private String partNumber;
    private String fieldName;
    private String oldValue;
    private String newValue;
    private LocalDateTime changedAt;
    private String reason;
    private Boolean isReviewed;
    private String reviewNote;
    private String reviewedBy;
    private LocalDateTime reviewedAt;

    public SpareConsumptionDiscrepancyDTO() {
    }

    public SpareConsumptionDiscrepancyDTO(Long id, String invoiceNumber, String orderNumber, String partNumber, String fieldName,
                                           String oldValue, String newValue, LocalDateTime changedAt, String reason,
                                           Boolean isReviewed, String reviewNote, String reviewedBy, LocalDateTime reviewedAt) {
        this.id = id;
        this.invoiceNumber = invoiceNumber;
        this.orderNumber = orderNumber;
        this.partNumber = partNumber;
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

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
    }

    public String getPartNumber() {
        return partNumber;
    }

    public void setPartNumber(String partNumber) {
        this.partNumber = partNumber;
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
