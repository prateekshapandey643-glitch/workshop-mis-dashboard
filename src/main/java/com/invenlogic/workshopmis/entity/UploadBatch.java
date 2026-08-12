package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// First-class, queryable record of one Excel upload (leadership review ask,
// 2026-08-07, requirement #2 - historical snapshot viewer). Before this, the
// only "batch" concept anywhere in this app was an in-memory UUID
// (uploadBatchId) stamped onto change-log rows and never persisted on its
// own - this table reuses that SAME uuid (see batchUuid) rather than
// inventing a second identifier, so a WarrantyClaimChangeLog/
// SpareConsumptionChangeLog row and its matching *Snapshot rows stay
// correlated to exactly one UploadBatch row via one shared value. Powers
// the batch picker on the new Snapshot Viewer tab ("show me the list of past
// uploads, by date") independently of the snapshot tables themselves.
@Entity
@Table(name = "upload_batch", uniqueConstraints = {
        @UniqueConstraint(name = "uq_upload_batch_entity_uuid", columnNames = {"entityType", "batchUuid"})
}, indexes = {
        @Index(name = "idx_upload_batch_entity_uploaded_at", columnList = "entityType,uploadedAt")
})
public class UploadBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // "WARRANTY_CLAIM" | "SPARE_CONSUMPTION" - see EntityType-style constants
    // on WarrantyExcelService/SpareConsumptionExcelService.
    private String entityType;

    private String batchUuid;

    private LocalDateTime uploadedAt;

    private String originalFilename;

    // Counts from the same import summary already returned to the uploader
    // (Map<String,Object> result in importWarranty()/importSpare()) -
    // duplicated here so the batch picker can show them without a second
    // query against the snapshot/change-log tables.
    private Integer rowCount;
    private Integer newCount;
    private Integer updatedCount;
    private Integer unchangedCount;

    public UploadBatch() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public String getBatchUuid() {
        return batchUuid;
    }

    public void setBatchUuid(String batchUuid) {
        this.batchUuid = batchUuid;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(LocalDateTime uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public void setOriginalFilename(String originalFilename) {
        this.originalFilename = originalFilename;
    }

    public Integer getRowCount() {
        return rowCount;
    }

    public void setRowCount(Integer rowCount) {
        this.rowCount = rowCount;
    }

    public Integer getNewCount() {
        return newCount;
    }

    public void setNewCount(Integer newCount) {
        this.newCount = newCount;
    }

    public Integer getUpdatedCount() {
        return updatedCount;
    }

    public void setUpdatedCount(Integer updatedCount) {
        this.updatedCount = updatedCount;
    }

    public Integer getUnchangedCount() {
        return unchangedCount;
    }

    public void setUnchangedCount(Integer unchangedCount) {
        this.unchangedCount = unchangedCount;
    }
}
