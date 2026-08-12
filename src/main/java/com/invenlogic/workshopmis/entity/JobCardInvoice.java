package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "job_card_invoice")
public class JobCardInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String jcNumber;
    private String invoiceNumber;
    private String status;
    private String serviceType;
    private String serviceAdvisorId;
    private String vehicleNumber;
    private String invoiceType;
    private String invoiceStatus;
    private LocalDate invoiceDate;
    private LocalDate invoiceCancelledDate;

    private Double totalInvoicedAmount;
    private Double totalTax;
    private Double totalLabour;
    private Double paidLabour;
    private Double invoicedLabour;
    private Double spareAmount;
    private Double labourAmount;

    private String chassisNo;
    private String claimType;
    private String branch;

    // Added after auditing a real "JOB CARD INVOICE" export - the job card's
    // own open/close dates are separate columns from the invoice date and
    // weren't captured at all before this.
    private LocalDate openDate;
    private LocalDate closedDate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getJcNumber() { return jcNumber; }
    public void setJcNumber(String jcNumber) { this.jcNumber = jcNumber; }

    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getServiceType() { return serviceType; }
    public void setServiceType(String serviceType) { this.serviceType = serviceType; }

    public String getServiceAdvisorId() { return serviceAdvisorId; }
    public void setServiceAdvisorId(String serviceAdvisorId) { this.serviceAdvisorId = serviceAdvisorId; }

    public String getVehicleNumber() { return vehicleNumber; }
    public void setVehicleNumber(String vehicleNumber) { this.vehicleNumber = vehicleNumber; }

    public String getInvoiceType() { return invoiceType; }
    public void setInvoiceType(String invoiceType) { this.invoiceType = invoiceType; }

    public String getInvoiceStatus() { return invoiceStatus; }
    public void setInvoiceStatus(String invoiceStatus) { this.invoiceStatus = invoiceStatus; }

    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }

    public LocalDate getInvoiceCancelledDate() { return invoiceCancelledDate; }
    public void setInvoiceCancelledDate(LocalDate invoiceCancelledDate) { this.invoiceCancelledDate = invoiceCancelledDate; }

    public Double getTotalInvoicedAmount() { return totalInvoicedAmount; }
    public void setTotalInvoicedAmount(Double totalInvoicedAmount) { this.totalInvoicedAmount = totalInvoicedAmount; }

    public Double getTotalTax() { return totalTax; }
    public void setTotalTax(Double totalTax) { this.totalTax = totalTax; }

    public Double getTotalLabour() { return totalLabour; }
    public void setTotalLabour(Double totalLabour) { this.totalLabour = totalLabour; }

    public Double getPaidLabour() { return paidLabour; }
    public void setPaidLabour(Double paidLabour) { this.paidLabour = paidLabour; }

    public Double getInvoicedLabour() { return invoicedLabour; }
    public void setInvoicedLabour(Double invoicedLabour) { this.invoicedLabour = invoicedLabour; }

    public Double getSpareAmount() { return spareAmount; }
    public void setSpareAmount(Double spareAmount) { this.spareAmount = spareAmount; }

    public Double getLabourAmount() { return labourAmount; }
    public void setLabourAmount(Double labourAmount) { this.labourAmount = labourAmount; }

    public String getChassisNo() { return chassisNo; }
    public void setChassisNo(String chassisNo) { this.chassisNo = chassisNo; }

    public String getClaimType() { return claimType; }
    public void setClaimType(String claimType) { this.claimType = claimType; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public LocalDate getOpenDate() { return openDate; }
    public void setOpenDate(LocalDate openDate) { this.openDate = openDate; }

    public LocalDate getClosedDate() { return closedDate; }
    public void setClosedDate(LocalDate closedDate) { this.closedDate = closedDate; }
}
