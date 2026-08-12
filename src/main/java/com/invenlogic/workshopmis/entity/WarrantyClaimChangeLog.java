package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// Generic per-field change log for WarrantyClaim - records every observed
// change to claimStatus/claimAmount/approvedAmount/settledAmount across
// Excel re-uploads (see WarrantyExcelService.importWarranty()), since the
// warranty_claim table itself only ever holds the current/latest value and
// silently overwrites whatever was there before on every re-upload. One row
// per (claim, field, transition) - a claim with 3 status changes and 1
// amount change over its lifetime gets 4 rows here, each independently
// timestamped to when THIS APP observed it (import time, not necessarily
// the exact moment it changed upstream - this app only ever sees periodic
// snapshot exports, not a live feed from the claim-creator system).
@Entity
@Table(name = "warranty_claim_change_log", indexes = {
        @Index(name = "idx_wccl_claim_number", columnList = "claimNumber"),
        @Index(name = "idx_wccl_jc_number", columnList = "jcNumber"),
        @Index(name = "idx_wccl_field_name", columnList = "fieldName")
})
public class WarrantyClaimChangeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String claimNumber;
    private String jcNumber;

    // "claimStatus" | "claimAmount" | "approvedAmount" | "settledAmount" -
    // see WarrantyClaimHistoryService for where these are compared/flagged.
    private String fieldName;

    // Stored as text (not a typed amount column) so one table covers both
    // the text claimStatus field and the numeric amount fields - null on a
    // claim's first-ever-seen entry for that field (nothing to compare
    // against yet).
    private String oldValue;
    private String newValue;

    private LocalDateTime changedAt;

    // Groups every row written by the same importWarranty() call, so "what
    // changed in this one upload" can be queried directly.
    private String uploadBatchId;

    // Review workflow (leadership follow-up ask, 2026-08-07) - lets a user
    // mark a flagged discrepancy as looked-at, with a free-text note and
    // reviewer name (no login/auth system exists in this app, so reviewedBy
    // is whatever name the reviewer types in, not a real identity - user's
    // own call). Nullable, no DB default, and no backfill of existing rows -
    // every read site (WarrantyClaimHistoryService) treats null the same as
    // "not reviewed", so a plain Hibernate ddl-auto ADD COLUMN is enough;
    // only rows created going forward are explicitly set to false at write
    // time (see WarrantyExcelService.logFieldChange()).
    private Boolean isReviewed;
    private String reviewNote;
    private String reviewedBy;
    private LocalDateTime reviewedAt;

    public WarrantyClaimChangeLog() {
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
