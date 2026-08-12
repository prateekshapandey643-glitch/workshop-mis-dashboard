package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "invoice_cancel")
public class InvoiceCancel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String jcNumber;

    private String invoiceNumber;

    private String cancelReason;

    private String cancelledBy;

    private String cancelDate;

    private Double labourAmount;

    private Double spareAmount;

    private Double invoiceAmount;

    private String branch;

    private String serviceAdvisor;

    // ---- Constructors ----
    public InvoiceCancel() {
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

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }

    public String getCancelledBy() {
        return cancelledBy;
    }

    public void setCancelledBy(String cancelledBy) {
        this.cancelledBy = cancelledBy;
    }

    public String getCancelDate() {
        return cancelDate;
    }

    public void setCancelDate(String cancelDate) {
        this.cancelDate = cancelDate;
    }

    public Double getLabourAmount() {
        return labourAmount;
    }

    public void setLabourAmount(Double labourAmount) {
        this.labourAmount = labourAmount;
    }

    public Double getSpareAmount() {
        return spareAmount;
    }

    public void setSpareAmount(Double spareAmount) {
        this.spareAmount = spareAmount;
    }

    public Double getInvoiceAmount() {
        return invoiceAmount;
    }

    public void setInvoiceAmount(Double invoiceAmount) {
        this.invoiceAmount = invoiceAmount;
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
}