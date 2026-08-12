package com.invenlogic.workshopmis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "otc_sale")
public class OtcSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String orderNumber;
    private String orderDate;
    private String status;
    private String orderType;
    private String subType;
    private String account;
    private String billingAccount;
    private String chassisNo;
    private String salesExecutive;
    private String team;

    // KNOWN SOURCE-DATA QUALITY ISSUE (not an app bug - do not "fix" via
    // code): the real portal export's own Active/Closed columns are
    // constant across every one of the 4,345 real rows - active is always
    // "Y", closed is always "N" - regardless of the row's actual `status`
    // (e.g. 3 rows with status="Closed" still show closed="N"). Verified
    // this app's importer reads these two columns correctly, faithfully,
    // straight from whatever the source file contains - the inconsistency
    // is already present in the upstream data, not introduced here. Nothing
    // in this app currently reads/displays either field, so there's no wrong
    // number on screen today - but don't build a future filter/report that
    // trusts these two columns as if they reliably tracked order lifecycle
    // state; use `status` instead. See audit_findings.md Medium #32.
    private String active;
    private String closed;

    private String branch;

    private Double orderValue;
    private Double totalPartsAmount;
    private Double partsTaxAmount;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }

    public String getOrderDate() { return orderDate; }
    public void setOrderDate(String orderDate) { this.orderDate = orderDate; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getOrderType() { return orderType; }
    public void setOrderType(String orderType) { this.orderType = orderType; }

    public String getSubType() { return subType; }
    public void setSubType(String subType) { this.subType = subType; }

    public String getAccount() { return account; }
    public void setAccount(String account) { this.account = account; }

    public String getBillingAccount() { return billingAccount; }
    public void setBillingAccount(String billingAccount) { this.billingAccount = billingAccount; }

    public String getChassisNo() { return chassisNo; }
    public void setChassisNo(String chassisNo) { this.chassisNo = chassisNo; }

    public String getSalesExecutive() { return salesExecutive; }
    public void setSalesExecutive(String salesExecutive) { this.salesExecutive = salesExecutive; }

    public String getTeam() { return team; }
    public void setTeam(String team) { this.team = team; }

    public String getActive() { return active; }
    public void setActive(String active) { this.active = active; }

    public String getClosed() { return closed; }
    public void setClosed(String closed) { this.closed = closed; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public Double getOrderValue() { return orderValue; }
    public void setOrderValue(Double orderValue) { this.orderValue = orderValue; }

    public Double getTotalPartsAmount() { return totalPartsAmount; }
    public void setTotalPartsAmount(Double totalPartsAmount) { this.totalPartsAmount = totalPartsAmount; }

    public Double getPartsTaxAmount() { return partsTaxAmount; }
    public void setPartsTaxAmount(Double partsTaxAmount) { this.partsTaxAmount = partsTaxAmount; }
}
