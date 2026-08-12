package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "spare_consumption")
public class SpareConsumption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String jcNumber;
    private String invoiceNumber;
    private String orderNumber;
    private String partNumber;
    private String partDescription;
    private String billingType; // Warranty / AMC / Paid / etc.
    private String branch; // Friendly city/branch name, e.g. "Indore" - derived from Order/JC Number.

    private Double soldQty;
    private Double labourAmount;
    private Double spareAmount;
    private Double totalInvoiceAmount;

    private String invoiceDate;

    // Added for Report Builder pivot field coverage - real columns on the
    // source spare-part-line-item export that were previously parsed for
    // nothing (tax amount after discount) or not read at all (the rest),
    // and so never available as pivot fields. See
    // SpareConsumptionExcelService for the header names these map from.
    private String division;
    private String invoiceStatus;
    private String modeOfPayment;
    private String invoiceType;
    private String partType;
    private String tmPartIndicator;
    private String productCategory;
    private String category;
    private String orderType;
    private String orderSubType;
    private String dealer;

    private Double rate;
    private Double taxAmountAfterDiscount;
    private Double cgst;
    private Double igst;
    private Double sgst;
    private Double utgst;

    public SpareConsumption() {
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

    public String getPartDescription() {
        return partDescription;
    }

    public void setPartDescription(String partDescription) {
        this.partDescription = partDescription;
    }

    public String getBillingType() {
        return billingType;
    }

    public void setBillingType(String billingType) {
        this.billingType = billingType;
    }

    public Double getSoldQty() {
        return soldQty;
    }

    public void setSoldQty(Double soldQty) {
        this.soldQty = soldQty;
    }

    public Long getId() {
        return id;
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

    public Double getTotalInvoiceAmount() {
        return totalInvoiceAmount;
    }

    public void setTotalInvoiceAmount(Double totalInvoiceAmount) {
        this.totalInvoiceAmount = totalInvoiceAmount;
    }

    public String getInvoiceDate() {
        return invoiceDate;
    }

    public void setInvoiceDate(String invoiceDate) {
        this.invoiceDate = invoiceDate;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getDivision() {
        return division;
    }

    public void setDivision(String division) {
        this.division = division;
    }

    public String getInvoiceStatus() {
        return invoiceStatus;
    }

    public void setInvoiceStatus(String invoiceStatus) {
        this.invoiceStatus = invoiceStatus;
    }

    public String getModeOfPayment() {
        return modeOfPayment;
    }

    public void setModeOfPayment(String modeOfPayment) {
        this.modeOfPayment = modeOfPayment;
    }

    public String getInvoiceType() {
        return invoiceType;
    }

    public void setInvoiceType(String invoiceType) {
        this.invoiceType = invoiceType;
    }

    public String getPartType() {
        return partType;
    }

    public void setPartType(String partType) {
        this.partType = partType;
    }

    public String getTmPartIndicator() {
        return tmPartIndicator;
    }

    public void setTmPartIndicator(String tmPartIndicator) {
        this.tmPartIndicator = tmPartIndicator;
    }

    public String getProductCategory() {
        return productCategory;
    }

    public void setProductCategory(String productCategory) {
        this.productCategory = productCategory;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getOrderType() {
        return orderType;
    }

    public void setOrderType(String orderType) {
        this.orderType = orderType;
    }

    public String getOrderSubType() {
        return orderSubType;
    }

    public void setOrderSubType(String orderSubType) {
        this.orderSubType = orderSubType;
    }

    public String getDealer() {
        return dealer;
    }

    public void setDealer(String dealer) {
        this.dealer = dealer;
    }

    public Double getRate() {
        return rate;
    }

    public void setRate(Double rate) {
        this.rate = rate;
    }

    public Double getTaxAmountAfterDiscount() {
        return taxAmountAfterDiscount;
    }

    public void setTaxAmountAfterDiscount(Double taxAmountAfterDiscount) {
        this.taxAmountAfterDiscount = taxAmountAfterDiscount;
    }

    public Double getCgst() {
        return cgst;
    }

    public void setCgst(Double cgst) {
        this.cgst = cgst;
    }

    public Double getIgst() {
        return igst;
    }

    public void setIgst(Double igst) {
        this.igst = igst;
    }

    public Double getSgst() {
        return sgst;
    }

    public void setSgst(Double sgst) {
        this.sgst = sgst;
    }

    public Double getUtgst() {
        return utgst;
    }

    public void setUtgst(Double utgst) {
        this.utgst = utgst;
    }
}