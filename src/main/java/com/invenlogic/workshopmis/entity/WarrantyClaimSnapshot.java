package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

// One full copy of a WarrantyClaim row, frozen at the moment one upload
// finished (leadership review ask, 2026-08-07, requirement #2). Mirrors
// WarrantyClaim's own fields 1:1, EXCEPT its `id` - a snapshot row's real
// identity is (uploadBatchId, claimNumber/jcNumber), not a PK that would
// falsely imply linkage across time to the live table's row. Populated by
// WarrantyExcelService.importWarranty() taking a full findAll() of
// warranty_claim right after that upload's own upserts land - see that
// method for why (and for the @Transactional wrapping the whole thing).
// uploadBatchId is a plain column, not a JPA relationship, matching this
// app's existing convention (WarrantyClaimChangeLog does the same with
// claimNumber/jcNumber rather than a real FK).
@Entity
@Table(name = "warranty_claim_snapshot", indexes = {
        @Index(name = "idx_wcs_batch", columnList = "uploadBatchId")
})
public class WarrantyClaimSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long uploadBatchId;

    private String jcNumber;
    private String claimNumber;
    private String claimStatus;
    private Double claimAmount;
    private Double approvedAmount;
    private Double settledAmount;
    private String vehicleNumber;
    private String branch;
    private String serviceAdvisor;
    private String prwoNumber;
    private String claimDate;
    private String vcmComment;
    private String claimSettledBySale;
    private String claimType;

    public WarrantyClaimSnapshot() {
    }

    /** Copies every business field off a live WarrantyClaim row - deliberately not its id. */
    public static WarrantyClaimSnapshot fromLive(WarrantyClaim c, Long uploadBatchId) {
        WarrantyClaimSnapshot s = new WarrantyClaimSnapshot();
        s.setUploadBatchId(uploadBatchId);
        s.setJcNumber(c.getJcNumber());
        s.setClaimNumber(c.getClaimNumber());
        s.setClaimStatus(c.getClaimStatus());
        s.setClaimAmount(c.getClaimAmount());
        s.setApprovedAmount(c.getApprovedAmount());
        s.setSettledAmount(c.getSettledAmount());
        s.setVehicleNumber(c.getVehicleNumber());
        s.setBranch(c.getBranch());
        s.setServiceAdvisor(c.getServiceAdvisor());
        s.setPrwoNumber(c.getPrwoNumber());
        s.setClaimDate(c.getClaimDate());
        s.setVcmComment(c.getVcmComment());
        s.setClaimSettledBySale(c.getClaimSettledBySale());
        s.setClaimType(c.getClaimType());
        return s;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUploadBatchId() {
        return uploadBatchId;
    }

    public void setUploadBatchId(Long uploadBatchId) {
        this.uploadBatchId = uploadBatchId;
    }

    public String getJcNumber() {
        return jcNumber;
    }

    public void setJcNumber(String jcNumber) {
        this.jcNumber = jcNumber;
    }

    public String getClaimNumber() {
        return claimNumber;
    }

    public void setClaimNumber(String claimNumber) {
        this.claimNumber = claimNumber;
    }

    public String getClaimStatus() {
        return claimStatus;
    }

    public void setClaimStatus(String claimStatus) {
        this.claimStatus = claimStatus;
    }

    public Double getClaimAmount() {
        return claimAmount;
    }

    public void setClaimAmount(Double claimAmount) {
        this.claimAmount = claimAmount;
    }

    public Double getApprovedAmount() {
        return approvedAmount;
    }

    public void setApprovedAmount(Double approvedAmount) {
        this.approvedAmount = approvedAmount;
    }

    public Double getSettledAmount() {
        return settledAmount;
    }

    public void setSettledAmount(Double settledAmount) {
        this.settledAmount = settledAmount;
    }

    public String getVehicleNumber() {
        return vehicleNumber;
    }

    public void setVehicleNumber(String vehicleNumber) {
        this.vehicleNumber = vehicleNumber;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getServiceAdvisor() {
        return serviceAdvisor;
    }

    public void setServiceAdvisor(String serviceAdvisor) {
        this.serviceAdvisor = serviceAdvisor;
    }

    public String getPrwoNumber() {
        return prwoNumber;
    }

    public void setPrwoNumber(String prwoNumber) {
        this.prwoNumber = prwoNumber;
    }

    public String getClaimDate() {
        return claimDate;
    }

    public void setClaimDate(String claimDate) {
        this.claimDate = claimDate;
    }

    public String getVcmComment() {
        return vcmComment;
    }

    public void setVcmComment(String vcmComment) {
        this.vcmComment = vcmComment;
    }

    public String getClaimSettledBySale() {
        return claimSettledBySale;
    }

    public void setClaimSettledBySale(String claimSettledBySale) {
        this.claimSettledBySale = claimSettledBySale;
    }

    public String getClaimType() {
        return claimType;
    }

    public void setClaimType(String claimType) {
        this.claimType = claimType;
    }
}
