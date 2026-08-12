package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Offtake = warehouse stock movement export (inventory going in/out), a
 * different data set from the invoice-level "Spare Consumption" upload. The
 * real portal export is UTF-16 tab-delimited, same as OTC - but this app's
 * OWN re-export (ExcelExportService.exportOfftake()) is a real .xlsx, and
 * re-uploading that used to be unconditionally decoded as UTF-16 text,
 * producing garbage and importing 0 rows with no error surfaced. See
 * audit_findings.md Critical #17. readTable() now tries Excel first (same
 * pattern already used by WarrantyExcelService/OtcSaleImportService for the
 * same problem), falling back to the original UTF-16 TSV reader for real
 * portal exports. Upserted by Order Number + Part Number + Line Item so a
 * daily re-upload updates existing rows instead of piling up duplicates.
 */
@Service
public class OfftakeImportService {

    private final OfftakeRepository offtakeRepository;

    public OfftakeImportService(OfftakeRepository offtakeRepository) {
        this.offtakeRepository = offtakeRepository;
    }

    public Map<String, Object> importOfftake(MultipartFile file) throws Exception {

        List<List<String>> table = readTable(file.getBytes());
        if (table.isEmpty()) {
            throw new IllegalArgumentException("File is empty.");
        }

        Map<String, Offtake> parsedByKey = new LinkedHashMap<>();
        List<String> skippedRows = new ArrayList<>();
        List<String> columnWarnings = new ArrayList<>();

        List<String> headerRow = table.get(0);
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String name = headerRow.get(i);
            if (name != null && !name.isBlank()) {
                col.put(name.trim().toLowerCase(), i);
            }
        }

        // "order #"/"part #" were exact-match-only - this app's own export
        // writes "Order Number"/"Part Number" instead, and these two
        // together are the required identifying key here, so that mismatch
        // alone zeroed out a reimport of this export (every row skipped as
        // "Missing Order # and Part #"). Same problem for warehouseCol/
        // divisionCol/vendorInvoiceCol below (export uses the human-readable
        // form, importer only looked for the SAP-portal abbreviation).
        Integer orderNumCol = firstMatch(col, "order #", "order number");
        Integer partNumCol = firstMatch(col, "part #", "part number");
        Integer partDescCol = col.get("part description");
        Integer txnDateCol = col.get("transaction date");
        Integer movementTypeCol = col.get("movement type");
        Integer statusCol = col.get("status");
        Integer orderTypeCol = col.get("order type");
        Integer warehouseCol = firstMatch(col, "ware house name", "warehouse");
        Integer divisionCol = firstMatch(col, "division name", "division");
        Integer vendorNameCol = col.get("vendor name");
        Integer vendorInvoiceCol = firstMatch(col, "vendor invoice #", "vendor invoice number");
        // Every other column in this file uses the spaced, human-readable
        // form ("Order #", "Part Description", "Transaction Date", ...) -
        // these two were the sole exception, looked up ONLY by an
        // underscored key that doesn't match that convention, with no
        // fallback at all (unlike invoiceDateCol/poDateCol right below,
        // which already learned this lesson for a different pair of
        // columns). That mismatch is why 100% of live rows show 0 for
        // both - see audit_findings.md Critical #7. Widened to firstMatch()
        // covering the spaced form first (the overwhelmingly likely real
        // header, given every sibling column uses it) with the original
        // underscored guess kept as a fallback.
        Integer totalInvoiceCol = firstMatch(col, "total invoice amount", "total_invoice_amount");
        Integer totalTaxCol = firstMatch(col, "total tax amount", "total_tax_amount");
        Integer challanQtyCol = firstMatch(col, "challan qty", "challan quantity");
        Integer recdQtyCol = firstMatch(col, "recd qty", "received qty", "recd quantity");
        Integer challanDateCol = col.get("challan date");
        Integer lineItemCol = col.get("line item");
        // Real exports have been seen with underscored headers ("Invoice_Date",
        // "Purchase_Order_Date") instead of the spaced form - without both
        // candidates these silently never matched anything and invoiceDate/
        // poDate stayed null on every row despite the columns being right there.
        Integer invoiceDateCol = firstMatch(col, "invoice date", "invoice_date");
        Integer poDateCol = firstMatch(col, "p.o date", "po date", "p.o. date", "purchase_order_date", "purchase order date");

        if (orderNumCol == null && partNumCol == null) {
            columnWarnings.add("Order Number and Part Number columns not found in header row - every row in this upload will be skipped (at least one is required).");
        }
        // Surfaces it loudly in the upload result if any of these 4
        // columns still don't match a future real file - live data shows
        // all 4 are 100% blank/zero right now, which was completely
        // invisible before this warning existed (both the totalInvoice/
        // totalTax case, which never had ANY fallback, and the invoice/po
        // date case, which already has a documented fallback whose real-
        // world match status was never actually confirmed against a live
        // upload). Same pattern just added to OtcSaleImportService.
        if (totalInvoiceCol == null) columnWarnings.add("Total Invoice Amount column not found in header row - defaulted to 0 for every row in this upload.");
        if (totalTaxCol == null) columnWarnings.add("Total Tax Amount column not found in header row - defaulted to 0 for every row in this upload.");
        if (invoiceDateCol == null) columnWarnings.add("Invoice Date column not found in header row - left blank for every row in this upload.");
        if (poDateCol == null) columnWarnings.add("P.O Date column not found in header row - left blank for every row in this upload.");

        for (int r = 1; r < table.size(); r++) {

            List<String> fields = table.get(r);
            int rowNumber = r + 1;

            String orderNumber = get(fields, orderNumCol);
            String partNumber = get(fields, partNumCol);

            if (orderNumber == null && partNumber == null) {
                skippedRows.add("Row " + rowNumber + ": Missing Order # and Part #");
                continue;
            }

            Offtake o = new Offtake();
            o.setOrderNumber(orderNumber);
            o.setPartNumber(partNumber);
            o.setPartDescription(get(fields, partDescCol));
            o.setTransactionDate(get(fields, txnDateCol));
            o.setMovementType(get(fields, movementTypeCol));
            o.setStatus(get(fields, statusCol));
            o.setOrderType(get(fields, orderTypeCol));
            o.setWarehouseName(get(fields, warehouseCol));
            o.setDivisionName(get(fields, divisionCol));
            o.setVendorName(get(fields, vendorNameCol));
            o.setVendorInvoiceNumber(get(fields, vendorInvoiceCol));
            o.setTotalInvoiceAmount(TsvUtils.parseCurrency(get(fields, totalInvoiceCol)));
            o.setTotalTaxAmount(TsvUtils.parseCurrency(get(fields, totalTaxCol)));
            o.setChallanQuantity(TsvUtils.parseCurrency(get(fields, challanQtyCol)));
            o.setRecdQty(TsvUtils.parseCurrency(get(fields, recdQtyCol)));
            o.setChallanDate(get(fields, challanDateCol));
            o.setLineItem(get(fields, lineItemCol));
            o.setInvoiceDate(get(fields, invoiceDateCol));
            o.setPoDate(get(fields, poDateCol));
            o.setBranch(deriveBranch(orderNumber));

            parsedByKey.put(naturalKey(orderNumber, partNumber, o.getLineItem()), o);
        }

        // Batch-fetch existing rows for every order number seen in this file, then
        // match precisely (order + part + line item) in Java so a daily re-upload
        // updates existing line items instead of creating duplicates.
        List<String> orderNumbers = new ArrayList<>();
        for (Offtake o : parsedByKey.values()) {
            if (o.getOrderNumber() != null) orderNumbers.add(o.getOrderNumber());
        }
        // Batched (5,000 per query) to stay well under Postgres/JDBC's ~65,535
        // bind-parameter limit on a single IN (...) query for large files.
        Map<String, Offtake> existingByKey = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(orderNumbers, 5000)) {
            for (Offtake e : offtakeRepository.findByOrderNumberIn(batch)) {
                existingByKey.put(naturalKey(e.getOrderNumber(), e.getPartNumber(), e.getLineItem()), e);
            }
        }

        List<Offtake> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (Map.Entry<String, Offtake> entry : parsedByKey.entrySet()) {

            Offtake parsed = entry.getValue();
            Offtake existingRow = existingByKey.get(entry.getKey());

            if (existingRow == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            boolean changed = !safeEquals(existingRow.getPartDescription(), parsed.getPartDescription())
                    || !safeEquals(existingRow.getTransactionDate(), parsed.getTransactionDate())
                    || !safeEquals(existingRow.getMovementType(), parsed.getMovementType())
                    || !safeEquals(existingRow.getStatus(), parsed.getStatus())
                    || !safeEquals(existingRow.getOrderType(), parsed.getOrderType())
                    || !safeEquals(existingRow.getWarehouseName(), parsed.getWarehouseName())
                    || !safeEquals(existingRow.getDivisionName(), parsed.getDivisionName())
                    || !safeEquals(existingRow.getVendorName(), parsed.getVendorName())
                    || !safeEquals(existingRow.getVendorInvoiceNumber(), parsed.getVendorInvoiceNumber())
                    || !safeEquals(existingRow.getTotalInvoiceAmount(), parsed.getTotalInvoiceAmount())
                    || !safeEquals(existingRow.getTotalTaxAmount(), parsed.getTotalTaxAmount())
                    || !safeEquals(existingRow.getChallanQuantity(), parsed.getChallanQuantity())
                    || !safeEquals(existingRow.getRecdQty(), parsed.getRecdQty())
                    || !safeEquals(existingRow.getChallanDate(), parsed.getChallanDate())
                    || !safeEquals(existingRow.getInvoiceDate(), parsed.getInvoiceDate())
                    || !safeEquals(existingRow.getPoDate(), parsed.getPoDate())
                    || !safeEquals(existingRow.getBranch(), parsed.getBranch());

            if (!changed) {
                unchangedCount++;
                continue;
            }

            existingRow.setPartDescription(parsed.getPartDescription());
            existingRow.setTransactionDate(parsed.getTransactionDate());
            existingRow.setMovementType(parsed.getMovementType());
            existingRow.setStatus(parsed.getStatus());
            existingRow.setOrderType(parsed.getOrderType());
            existingRow.setWarehouseName(parsed.getWarehouseName());
            existingRow.setDivisionName(parsed.getDivisionName());
            existingRow.setVendorName(parsed.getVendorName());
            existingRow.setVendorInvoiceNumber(parsed.getVendorInvoiceNumber());
            existingRow.setTotalInvoiceAmount(parsed.getTotalInvoiceAmount());
            existingRow.setTotalTaxAmount(parsed.getTotalTaxAmount());
            existingRow.setChallanQuantity(parsed.getChallanQuantity());
            existingRow.setRecdQty(parsed.getRecdQty());
            existingRow.setChallanDate(parsed.getChallanDate());
            existingRow.setInvoiceDate(parsed.getInvoiceDate());
            existingRow.setPoDate(parsed.getPoDate());
            existingRow.setBranch(parsed.getBranch());

            toSave.add(existingRow);
            updatedCount++;
        }

        offtakeRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByKey.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("columnWarnings", columnWarnings);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Offtake records.");

        return result;
    }

    /** Order Number + Part Number + Line Item together identify a unique Offtake line item across re-uploads. */
    private String naturalKey(String orderNumber, String partNumber, String lineItem) {
        return (orderNumber == null ? "" : orderNumber) + "|" +
               (partNumber == null ? "" : partNumber) + "|" +
               (lineItem == null ? "" : lineItem);
    }

    private boolean safeEquals(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    // Accepts both the real UTF-16 tab-delimited portal export and a real
    // .xlsx (this app's own re-export, or a genuine Excel file) - tries
    // Excel first via Apache POI, falls back to delimited text (auto-
    // detecting charset/delimiter) if POI can't recognize the format. Same
    // pattern as WarrantyExcelService.readTable()/OtcSaleImportService.readTable().
    private List<List<String>> readTable(byte[] bytes) throws Exception {
        try {
            return readAsExcel(bytes);
        } catch (Exception excelError) {
            try {
                return readAsDelimitedText(bytes);
            } catch (Exception textError) {
                throw excelError;
            }
        }
    }

    private List<List<String>> readAsExcel(byte[] bytes) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheetAt(0);
            for (Row row : sheet) {
                int lastCol = Math.max(row.getLastCellNum(), 0);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < lastCol; c++) {
                    cells.add(getCellValue(row.getCell(c)));
                }
                rows.add(cells);
            }
        }
        return rows;
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue().trim();
            // No (long) cast here (unlike some sibling *ExcelService classes) -
            // this branch only ever fires on the new Excel-reading fallback
            // path (real TSV uploads never reach this method), and it's the
            // only path back into currency fields like Total Invoice Amount,
            // which are real fractional amounts - truncating them on
            // reimport of this app's own export would silently drop the cents.
            if (cell.getCellType() == CellType.NUMERIC) return String.valueOf(cell.getNumericCellValue());
            if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    private List<List<String>> readAsDelimitedText(byte[] bytes) {
        Charset charset = TsvUtils.detectCharset(bytes);
        String content = new String(bytes, charset);
        if (!content.isEmpty() && content.charAt(0) == '﻿') {
            content = content.substring(1);
        }
        String[] lines = content.split("\r\n|\n|\r");
        if (lines.length == 0) {
            throw new IllegalArgumentException("Empty file.");
        }
        char delimiter = TsvUtils.detectDelimiter(lines[0]);

        List<List<String>> rows = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank()) continue;
            rows.add(TsvUtils.splitLine(line, delimiter));
        }
        return rows;
    }

    private String get(List<String> fields, Integer index) {
        if (index == null || index >= fields.size()) return null;
        return TsvUtils.blankToNull(fields.get(index));
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    @SafeVarargs
    private final Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    // Order # format: "<prefix>-<dealer code>-<branch code>-<year>-<seq>",
    // e.g. "CPPUR-ShrBsr-EP1-2627-000007". parts[1] is the constant dealer
    // code - the real branch code is parts[2], translated to a friendly city name.
    private String deriveBranch(String orderNumber) {
        if (orderNumber == null) return null;
        String[] parts = orderNumber.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }
}
