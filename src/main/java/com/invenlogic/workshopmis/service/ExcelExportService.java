package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.entity.ServiceAdvisor;
import com.invenlogic.workshopmis.entity.WarrantyClaim;
import com.invenlogic.workshopmis.entity.InvoiceCancel;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.entity.JobCardInvoice;

import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.repository.ServiceAdvisorRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimRepository;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

@Service
public class ExcelExportService {

    private final JobCardRepository jobCardRepository;
    private final ServiceAdvisorRepository serviceAdvisorRepository;
    private final WarrantyClaimRepository warrantyClaimRepository;
    private final InvoiceCancelRepository invoiceCancelRepository;
    private final SpareConsumptionRepository spareConsumptionRepository;
    private final OtcSaleRepository otcSaleRepository;
    private final OfftakeRepository offtakeRepository;
    private final JobCardInvoiceRepository jobCardInvoiceRepository;

    public ExcelExportService(JobCardRepository jobCardRepository,
                               ServiceAdvisorRepository serviceAdvisorRepository,
                               WarrantyClaimRepository warrantyClaimRepository,
                               InvoiceCancelRepository invoiceCancelRepository,
                               SpareConsumptionRepository spareConsumptionRepository,
                               OtcSaleRepository otcSaleRepository,
                               OfftakeRepository offtakeRepository,
                               JobCardInvoiceRepository jobCardInvoiceRepository) {
        this.jobCardRepository = jobCardRepository;
        this.serviceAdvisorRepository = serviceAdvisorRepository;
        this.warrantyClaimRepository = warrantyClaimRepository;
        this.invoiceCancelRepository = invoiceCancelRepository;
        this.spareConsumptionRepository = spareConsumptionRepository;
        this.otcSaleRepository = otcSaleRepository;
        this.offtakeRepository = offtakeRepository;
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
    }

    private ByteArrayOutputStream writeWorkbook(Workbook workbook) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out;
    }

    private void writeHeader(Sheet sheet, String[] columns) {
        Row header = sheet.createRow(0);
        for (int i = 0; i < columns.length; i++) {
            header.createCell(i).setCellValue(columns[i]);
        }
    }

    private void autoSize(Sheet sheet, int columnCount) {
        for (int i = 0; i < columnCount; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    // ---------- 1. Job Cards ----------
    // Used to write "JC Number"/"Service Advisor"/"Vehicle Number"/"Delay
    // Reason" while the importer looked for "jc #"/"service advisor id"/
    // "veh registration no"/"job card delay reason", and omitted Created/
    // Closed Date, Extra Charge, Chassis No, Model, Job Type and Total
    // Invoiced Amount entirely. Since JC Number is the sole required key
    // here, that one mismatch alone zeroed out a reimport of this export
    // (every row skipped as "Missing JC Number") - see
    // audit_findings.md Critical #15.
    public ByteArrayOutputStream exportJobCards() throws IOException {
        List<JobCard> list = jobCardRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("JobCards");

        String[] columns = {"JC Number", "Vehicle Number", "Service Advisor", "Branch", "Status", "Service Type",
                "Delay Reason", "Job Card Created Date", "Job Card Closed Date", "Extra Charge", "Chassis No",
                "Model", "Job Type", "Total Invoiced Amount"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (JobCard jc : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(jc.getJcNumber());
            row.createCell(1).setCellValue(jc.getVehicleNumber());
            row.createCell(2).setCellValue(jc.getServiceAdvisor());
            row.createCell(3).setCellValue(jc.getBranch());
            row.createCell(4).setCellValue(jc.getStatus());
            row.createCell(5).setCellValue(jc.getServiceType());
            row.createCell(6).setCellValue(jc.getDelayReason());
            row.createCell(7).setCellValue(jc.getOpenDate() != null ? jc.getOpenDate().toString() : null);
            row.createCell(8).setCellValue(jc.getClosedDate() != null ? jc.getClosedDate().toString() : null);
            row.createCell(9).setCellValue(jc.getExtraCharge() != null ? jc.getExtraCharge() : 0);
            row.createCell(10).setCellValue(jc.getChassisNo());
            row.createCell(11).setCellValue(jc.getModel());
            row.createCell(12).setCellValue(jc.getJobType());
            row.createCell(13).setCellValue(jc.getTotalInvoicedAmount() != null ? jc.getTotalInvoicedAmount() : 0);
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 2. Service Advisors ----------
    public ByteArrayOutputStream exportServiceAdvisors() throws IOException {
        List<ServiceAdvisor> list = serviceAdvisorRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("ServiceAdvisors");

        String[] columns = {"Advisor ID", "Advisor Name", "Branch", "Location"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (ServiceAdvisor sa : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(sa.getAdvisorId());
            row.createCell(1).setCellValue(sa.getAdvisorName());
            row.createCell(2).setCellValue(sa.getBranch());
            row.createCell(3).setCellValue(sa.getLocation());
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 3. Warranty Claims ----------
    public ByteArrayOutputStream exportWarrantyClaims() throws IOException {
        List<WarrantyClaim> list = warrantyClaimRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("WarrantyClaims");

        // Headers match exactly what WarrantyExcelService.importWarranty() looks
        // for (case-insensitively) - so this export can be edited and fed straight
        // back into the upload endpoint without silently dropping/nulling fields
        // the importer doesn't recognize under a different name (it previously
        // used "JC Number"/"Claim Amount"/etc., none of which import matched -
        // a re-upload would have nulled jcNumber and zeroed every amount on all
        // real claims). Labour/parts amounts aren't stored separately once
        // summed on first import, so the importer accepts "Claim Amount"/
        // "Approved Amount"/"Settled Amount" directly as a fallback whenever the
        // breakdown columns a real business file normally has aren't present.
        String[] columns = {"JC #", "Claim Number", "Claim Status", "Claim Type", "Service Advisor ID",
                "Claim Amount", "Approved Amount", "Settled Amount", "Vehicle Number", "Branch",
                "PRWO Number", "Claim Date", "VCM Comment", "Claim Settled By Sale"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (WarrantyClaim w : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(w.getJcNumber());
            row.createCell(1).setCellValue(w.getClaimNumber());
            row.createCell(2).setCellValue(w.getClaimStatus());
            row.createCell(3).setCellValue(w.getClaimType());
            row.createCell(4).setCellValue(w.getServiceAdvisor());
            row.createCell(5).setCellValue(w.getClaimAmount() != null ? w.getClaimAmount() : 0);
            row.createCell(6).setCellValue(w.getApprovedAmount() != null ? w.getApprovedAmount() : 0);
            row.createCell(7).setCellValue(w.getSettledAmount() != null ? w.getSettledAmount() : 0);
            row.createCell(8).setCellValue(w.getVehicleNumber());
            row.createCell(9).setCellValue(w.getBranch());
            row.createCell(10).setCellValue(w.getPrwoNumber());
            row.createCell(11).setCellValue(w.getClaimDate());
            row.createCell(12).setCellValue(w.getVcmComment());
            row.createCell(13).setCellValue(w.getClaimSettledBySale());
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 4. Invoice Cancel ----------
    public ByteArrayOutputStream exportInvoiceCancel() throws IOException {
        List<InvoiceCancel> list = invoiceCancelRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("InvoiceCancel");

        String[] columns = {"JC Number", "Invoice Number", "Cancel Reason", "Cancelled By", "Cancel Date", "Labour Amount", "Spare Amount", "Invoice Amount", "Branch", "Service Advisor"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (InvoiceCancel ic : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(ic.getJcNumber());
            row.createCell(1).setCellValue(ic.getInvoiceNumber());
            row.createCell(2).setCellValue(ic.getCancelReason());
            row.createCell(3).setCellValue(ic.getCancelledBy());
            row.createCell(4).setCellValue(ic.getCancelDate());
            row.createCell(5).setCellValue(ic.getLabourAmount() != null ? ic.getLabourAmount() : 0);
            row.createCell(6).setCellValue(ic.getSpareAmount() != null ? ic.getSpareAmount() : 0);
            row.createCell(7).setCellValue(ic.getInvoiceAmount() != null ? ic.getInvoiceAmount() : 0);
            row.createCell(8).setCellValue(ic.getBranch());
            row.createCell(9).setCellValue(ic.getServiceAdvisor());
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 5. Spare Consumption ----------
    // Used to omit Part No/Order Number/Part Desc/Billing Type/Sold Qty
    // entirely, and Order Number and Part No together are half the natural
    // key SpareConsumptionExcelService upserts on - reimporting this export
    // couldn't recover them, so every line item on the same invoice collapsed
    // onto one key while parsing (only the last one survived) and the result
    // never matched any existing row's real key, landing as a brand-new
    // duplicate row instead of an update. Now writes every field the
    // importer can use, so its own export round-trips losslessly instead of
    // silently discarding/duplicating data on reimport. See
    // audit_findings.md Critical #13.
    public ByteArrayOutputStream exportSpareConsumption() throws IOException {
        List<SpareConsumption> list = spareConsumptionRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("SpareConsumption");

        // Found while running the test suite (2026-08-07, unrelated to
        // today's snapshot-viewer/review-workflow work) - this export was
        // missing every "Report Builder pivot field" column
        // (division/invoiceStatus/rate/cgst/igst/sgst/utgst/etc.)
        // SpareConsumptionExcelService.importSpare() has read for a while
        // (see that class's own column list). A re-upload of this export
        // therefore always reset those columns' numeric fields to 0.0 -
        // matches audit_findings.md's "Spare Consumption fails to
        // round-trip through its own export/import path" finding, now
        // caught concretely by SpareConsumptionExportImportRoundTripTest.
        // All columns added here so a re-upload of this export is actually
        // lossless, matching every field importSpare() knows how to read.
        String[] columns = {"JC Number", "Order Number", "Invoice Number", "Part No", "Part Desc", "Billing Type",
                "Sold Qty", "Invoice Date", "Labour Amount", "Spare Amount", "Total Invoice Amount",
                "Division", "Invoice Status", "Mode Of Payment", "Invoice Type", "Part Type", "TM Part Indicator",
                "Product Category", "Category", "Order Type", "Order Sub-Type", "Dealer",
                "Rate", "Tax Amount After Discount", "CGST", "IGST", "SGST", "UTGST"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (SpareConsumption sc : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(sc.getJcNumber());
            row.createCell(1).setCellValue(sc.getOrderNumber());
            row.createCell(2).setCellValue(sc.getInvoiceNumber());
            row.createCell(3).setCellValue(sc.getPartNumber());
            row.createCell(4).setCellValue(sc.getPartDescription());
            row.createCell(5).setCellValue(sc.getBillingType());
            row.createCell(6).setCellValue(sc.getSoldQty() != null ? sc.getSoldQty() : 0);
            row.createCell(7).setCellValue(sc.getInvoiceDate());
            row.createCell(8).setCellValue(sc.getLabourAmount() != null ? sc.getLabourAmount() : 0);
            row.createCell(9).setCellValue(sc.getSpareAmount() != null ? sc.getSpareAmount() : 0);
            row.createCell(10).setCellValue(sc.getTotalInvoiceAmount() != null ? sc.getTotalInvoiceAmount() : 0);
            row.createCell(11).setCellValue(sc.getDivision());
            row.createCell(12).setCellValue(sc.getInvoiceStatus());
            row.createCell(13).setCellValue(sc.getModeOfPayment());
            row.createCell(14).setCellValue(sc.getInvoiceType());
            row.createCell(15).setCellValue(sc.getPartType());
            row.createCell(16).setCellValue(sc.getTmPartIndicator());
            row.createCell(17).setCellValue(sc.getProductCategory());
            row.createCell(18).setCellValue(sc.getCategory());
            row.createCell(19).setCellValue(sc.getOrderType());
            row.createCell(20).setCellValue(sc.getOrderSubType());
            row.createCell(21).setCellValue(sc.getDealer());
            row.createCell(22).setCellValue(sc.getRate() != null ? sc.getRate() : 0);
            row.createCell(23).setCellValue(sc.getTaxAmountAfterDiscount() != null ? sc.getTaxAmountAfterDiscount() : 0);
            row.createCell(24).setCellValue(sc.getCgst() != null ? sc.getCgst() : 0);
            row.createCell(25).setCellValue(sc.getIgst() != null ? sc.getIgst() : 0);
            row.createCell(26).setCellValue(sc.getSgst() != null ? sc.getSgst() : 0);
            row.createCell(27).setCellValue(sc.getUtgst() != null ? sc.getUtgst() : 0);
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 6. OTC Sales ----------
    // Used to write "Order Number"/"Chassis No" while the importer looked
    // for "order #"/"chassis #", and omitted Active/Closed entirely. Since
    // Order Number is the sole required key here, that one mismatch alone
    // zeroed out a reimport of this export (every row skipped as "Missing
    // Order #") - compounded by the importer unconditionally decoding any
    // upload as UTF-16 delimited text, so a real .xlsx re-upload didn't even
    // get as far as header matching before producing garbage. See
    // audit_findings.md Critical #16.
    public ByteArrayOutputStream exportOtc() throws IOException {
        List<OtcSale> list = otcSaleRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("OTC");

        String[] columns = {"Order Number", "Order Date", "Status", "Order Type", "Sub Type", "Account",
                "Billing Account", "Chassis No", "Sales Executive", "Team", "Active", "Closed", "Branch",
                "Order Value", "Total Parts Amount", "Parts Tax Amount"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (OtcSale o : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(o.getOrderNumber());
            row.createCell(1).setCellValue(o.getOrderDate());
            row.createCell(2).setCellValue(o.getStatus());
            row.createCell(3).setCellValue(o.getOrderType());
            row.createCell(4).setCellValue(o.getSubType());
            row.createCell(5).setCellValue(o.getAccount());
            row.createCell(6).setCellValue(o.getBillingAccount());
            row.createCell(7).setCellValue(o.getChassisNo());
            row.createCell(8).setCellValue(o.getSalesExecutive());
            row.createCell(9).setCellValue(o.getTeam());
            row.createCell(10).setCellValue(o.getActive());
            row.createCell(11).setCellValue(o.getClosed());
            row.createCell(12).setCellValue(o.getBranch());
            row.createCell(13).setCellValue(o.getOrderValue() != null ? o.getOrderValue() : 0);
            row.createCell(14).setCellValue(o.getTotalPartsAmount() != null ? o.getTotalPartsAmount() : 0);
            row.createCell(15).setCellValue(o.getPartsTaxAmount() != null ? o.getPartsTaxAmount() : 0);
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 7. Offtake ----------
    public ByteArrayOutputStream exportOfftake() throws IOException {
        List<Offtake> list = offtakeRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Offtake");

        String[] columns = {"Order Number", "Part Number", "Part Description", "Transaction Date",
                "Movement Type", "Status", "Order Type", "Warehouse", "Division", "Vendor Name",
                "Vendor Invoice Number", "Branch", "Total Invoice Amount", "Total Tax Amount",
                "Challan Quantity", "Recd Qty", "Challan Date", "Line Item", "Invoice Date", "PO Date"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (Offtake o : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(o.getOrderNumber());
            row.createCell(1).setCellValue(o.getPartNumber());
            row.createCell(2).setCellValue(o.getPartDescription());
            row.createCell(3).setCellValue(o.getTransactionDate());
            row.createCell(4).setCellValue(o.getMovementType());
            row.createCell(5).setCellValue(o.getStatus());
            row.createCell(6).setCellValue(o.getOrderType());
            row.createCell(7).setCellValue(o.getWarehouseName());
            row.createCell(8).setCellValue(o.getDivisionName());
            row.createCell(9).setCellValue(o.getVendorName());
            row.createCell(10).setCellValue(o.getVendorInvoiceNumber());
            row.createCell(11).setCellValue(o.getBranch());
            row.createCell(12).setCellValue(o.getTotalInvoiceAmount() != null ? o.getTotalInvoiceAmount() : 0);
            row.createCell(13).setCellValue(o.getTotalTaxAmount() != null ? o.getTotalTaxAmount() : 0);
            row.createCell(14).setCellValue(o.getChallanQuantity() != null ? o.getChallanQuantity() : 0);
            row.createCell(15).setCellValue(o.getRecdQty() != null ? o.getRecdQty() : 0);
            row.createCell(16).setCellValue(o.getChallanDate());
            row.createCell(17).setCellValue(o.getLineItem());
            row.createCell(18).setCellValue(o.getInvoiceDate());
            row.createCell(19).setCellValue(o.getPoDate());
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }

    // ---------- 8. Job Card Invoice ----------
    // Used to omit Invoice Date/Invoice Cancelled Date/Job Card Created
    // Date/Job Card Closed Date/Paid Labour/Invoiced Labour/Claim Type
    // entirely, and use "JC Number"/"Vehicle Number" while the importer
    // looked for "jc #"/"veh registration no" - since Invoice Number (not JC
    // Number) is the natural key here, a reimport didn't skip those rows, it
    // matched them and overwrote jcNumber/branch/vehicleNumber with null.
    // Now writes every field the importer can use, so its own export
    // round-trips losslessly instead of silently corrupting matched rows on
    // reimport. See audit_findings.md Critical #14.
    public ByteArrayOutputStream exportJobCardInvoice() throws IOException {
        List<JobCardInvoice> list = jobCardInvoiceRepository.findAll();
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("JobCardInvoice");

        String[] columns = {"JC Number", "Invoice Number", "Status", "Service Type", "Service Advisor Id",
                "Vehicle Number", "Invoice Type", "Invoice Status", "Invoice Date", "Invoice Cancelled Date",
                "Job Card Created Date", "Job Card Closed Date", "Chassis No", "Branch", "Claim Type",
                "Total Invoiced Amount", "Total Tax", "Total Labour", "Paid Labour", "Invoiced Labour",
                "Spare Amount", "Labour Amount"};
        writeHeader(sheet, columns);

        int rowIdx = 1;
        for (JobCardInvoice i : list) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(i.getJcNumber());
            row.createCell(1).setCellValue(i.getInvoiceNumber());
            row.createCell(2).setCellValue(i.getStatus());
            row.createCell(3).setCellValue(i.getServiceType());
            row.createCell(4).setCellValue(i.getServiceAdvisorId());
            row.createCell(5).setCellValue(i.getVehicleNumber());
            row.createCell(6).setCellValue(i.getInvoiceType());
            row.createCell(7).setCellValue(i.getInvoiceStatus());
            row.createCell(8).setCellValue(i.getInvoiceDate() != null ? i.getInvoiceDate().toString() : null);
            row.createCell(9).setCellValue(i.getInvoiceCancelledDate() != null ? i.getInvoiceCancelledDate().toString() : null);
            row.createCell(10).setCellValue(i.getOpenDate() != null ? i.getOpenDate().toString() : null);
            row.createCell(11).setCellValue(i.getClosedDate() != null ? i.getClosedDate().toString() : null);
            row.createCell(12).setCellValue(i.getChassisNo());
            row.createCell(13).setCellValue(i.getBranch());
            row.createCell(14).setCellValue(i.getClaimType());
            row.createCell(15).setCellValue(i.getTotalInvoicedAmount() != null ? i.getTotalInvoicedAmount() : 0);
            row.createCell(16).setCellValue(i.getTotalTax() != null ? i.getTotalTax() : 0);
            row.createCell(17).setCellValue(i.getTotalLabour() != null ? i.getTotalLabour() : 0);
            row.createCell(18).setCellValue(i.getPaidLabour() != null ? i.getPaidLabour() : 0);
            row.createCell(19).setCellValue(i.getInvoicedLabour() != null ? i.getInvoicedLabour() : 0);
            row.createCell(20).setCellValue(i.getSpareAmount() != null ? i.getSpareAmount() : 0);
            row.createCell(21).setCellValue(i.getLabourAmount() != null ? i.getLabourAmount() : 0);
        }
        autoSize(sheet, columns.length);
        return writeWorkbook(workbook);
    }
}