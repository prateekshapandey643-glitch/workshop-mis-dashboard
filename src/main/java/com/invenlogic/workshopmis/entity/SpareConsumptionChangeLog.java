package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// Generic per-field change log for SpareConsumption - same pattern as
// WarrantyClaimChangeLog, one row per (line item, field, transition) rather
// than one row per line item, since the spare_consumption table itself only
// ever holds the current/latest value and silently overwrites whatever was
// there before on every re-upload.
//
// A Spare Consumption line item is uniquely identified by (Invoice Number,
// Part No) - see SpareConsumptionExcelService.importSpare() for where these
// are compared/logged, and its own comment on why a blank Part No line is
// skipped entirely rather than logged under a collision-prone key.
@Entity
@Table(name = "spare_consumption_change_log", indexes = {
        @Index(name = "idx_sccl_invoice_number", columnList = "invoiceNumber"),
        @Index(name = "idx_sccl_part_number", columnList = "partNumber"),
        @Index(name = "idx_sccl_field_name", columnList = "fieldName")
})
public class SpareConsumptionChangeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String invoiceNumber;
    private String partNumber;

    // Secondary reference fields (not part of the matching key) - carried
    // along purely so the Claim History-style screen can show which order/
    // job card a flagged line item belongs to, same role jcNumber plays on
    // WarrantyClaimChangeLog.
    private String orderNumber;
    private String jcNumber;

    // "invoiceStatus" | "rate" | "soldQty" | "value" | "taxAmountAfterDiscount"
    // | "cgst" | "igst" | "sgst" | "utgst" - see SpareConsumptionHistoryService
    // for which of these are also checked for suspicious transitions.
    private String fieldName;

    // Stored as text (not a typed amount column) so one table covers both
    // the text invoiceStatus field and the numeric fields - null on a line
    // item's first-ever-seen entry for that field (nothing to compare
    // against yet).
    private String oldValue;
    private String newValue;

    private LocalDateTime changedAt;

    // Groups every row written by the same importSpare() call, so "what
    // changed in this one upload" can be queried directly.
    private String uploadBatchId;

    // Review workflow - see WarrantyClaimChangeLog's own comment (mirrors it
    // exactly): nullable, no backfill, null read as "not reviewed" everywhere.
    private Boolean isReviewed;
    private String reviewNote;
    private String reviewedBy;
    private LocalDateTime reviewedAt;

    public SpareConsumptionChangeLog() {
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

    public String getPartNumber() {
        return partNumber;
    }

    public void setPartNumber(String partNumber) {
        this.partNumber = partNumber;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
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

    public String getUploadBatchId() {
        return uploadBatchId;
    }

    public void setUploadBatchId(String uploadBatchId) {
        this.uploadBatchId = uploadBatchId;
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
