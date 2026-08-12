package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "offtake")
public class Offtake {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String orderNumber;
    private String partNumber;
    private String partDescription;
    private String transactionDate;
    private String movementType;
    private String status;
    private String orderType;
    private String warehouseName;
    private String divisionName;
    private String vendorName;
    private String vendorInvoiceNumber;
    private String branch;

    private Double totalInvoiceAmount;
    private Double totalTaxAmount;

    private Double challanQuantity;
    private Double recdQty;
    private String challanDate;
    private String lineItem;
    private String invoiceDate;
    private String poDate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }

    public String getPartNumber() { return partNumber; }
    public void setPartNumber(String partNumber) { this.partNumber = partNumber; }

    public String getPartDescription() { return partDescription; }
    public void setPartDescription(String partDescription) { this.partDescription = partDescription; }

    public String getTransactionDate() { return transactionDate; }
    public void setTransactionDate(String transactionDate) { this.transactionDate = transactionDate; }

    public String getMovementType() { return movementType; }
    public void setMovementType(String movementType) { this.movementType = movementType; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getOrderType() { return orderType; }
    public void setOrderType(String orderType) { this.orderType = orderType; }

    public String getWarehouseName() { return warehouseName; }
    public void setWarehouseName(String warehouseName) { this.warehouseName = warehouseName; }

    public String getDivisionName() { return divisionName; }
    public void setDivisionName(String divisionName) { this.divisionName = divisionName; }

    public String getVendorName() { return vendorName; }
    public void setVendorName(String vendorName) { this.vendorName = vendorName; }

    public String getVendorInvoiceNumber() { return vendorInvoiceNumber; }
    public void setVendorInvoiceNumber(String vendorInvoiceNumber) { this.vendorInvoiceNumber = vendorInvoiceNumber; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public Double getTotalInvoiceAmount() { return totalInvoiceAmount; }
    public void setTotalInvoiceAmount(Double totalInvoiceAmount) { this.totalInvoiceAmount = totalInvoiceAmount; }

    public Double getTotalTaxAmount() { return totalTaxAmount; }
    public void setTotalTaxAmount(Double totalTaxAmount) { this.totalTaxAmount = totalTaxAmount; }

    public Double getChallanQuantity() { return challanQuantity; }
    public void setChallanQuantity(Double challanQuantity) { this.challanQuantity = challanQuantity; }

    public Double getRecdQty() { return recdQty; }
    public void setRecdQty(Double recdQty) { this.recdQty = recdQty; }

    public String getChallanDate() { return challanDate; }
    public void setChallanDate(String challanDate) { this.challanDate = challanDate; }

    public String getLineItem() { return lineItem; }
    public void setLineItem(String lineItem) { this.lineItem = lineItem; }

    public String getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(String invoiceDate) { this.invoiceDate = invoiceDate; }

    public String getPoDate() { return poDate; }
    public void setPoDate(String poDate) { this.poDate = poDate; }
}
