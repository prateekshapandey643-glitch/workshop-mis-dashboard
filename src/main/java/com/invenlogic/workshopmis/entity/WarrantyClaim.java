package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "warranty_claim")
public class WarrantyClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String jcNumber;

    private String claimNumber;

    private String claimStatus; // Open, Submitted, Approved, Rejected, Settled, Pending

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

    // Added after auditing a real "warranty claim data" export - without this,
    // every Warranty Claim row had no billing/claim type at all, so it was
    // silently excluded from the Report Builder's cross-source Billing Type
    // filter (which reads claimType ?? billingType ?? null).
    private String claimType;

    // ---- Constructors ----
    public WarrantyClaim() {
    }

    // ---- Getters and Setters ----
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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