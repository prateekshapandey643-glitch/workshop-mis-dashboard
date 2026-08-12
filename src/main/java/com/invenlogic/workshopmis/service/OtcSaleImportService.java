package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.util.*;

/**
 * OTC (Over-The-Counter spare parts sale) export. The real portal export is
 * a UTF-16, tab-delimited CSV with quoted fields (see {@link TsvUtils}) - but
 * this app's OWN re-export (ExcelExportService.exportOtc()) is a real
 * .xlsx, and re-uploading that used to be unconditionally decoded as UTF-16
 * text, producing garbage and importing 0 rows with no error surfaced. See
 * audit_findings.md Critical #16. readTable() now tries Excel first (same
 * "try Excel, fall back to delimited text" pattern already used by
 * WarrantyExcelService for the same "some .xlsx-named files are actually
 * plain text" problem), falling back to the original UTF-16 TSV reader for
 * real portal exports.
 */
@Service
public class OtcSaleImportService {

    private final OtcSaleRepository otcSaleRepository;

    public OtcSaleImportService(OtcSaleRepository otcSaleRepository) {
        this.otcSaleRepository = otcSaleRepository;
    }

    public Map<String, Object> importOtc(MultipartFile file) throws Exception {

        List<List<String>> table = readTable(file.getBytes());
        if (table.isEmpty()) {
            throw new IllegalArgumentException("File is empty.");
        }

        Map<String, OtcSale> parsedByOrder = new LinkedHashMap<>();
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

        // "order #" was exact-match-only - this app's own export writes
        // "Order Number" instead, and Order Number is the SOLE required key
        // here (no fallback identifier), so that mismatch alone zeroed out
        // a reimport of this export (every row skipped as "Missing Order #").
        Integer orderNumCol = firstMatch(col, "order #", "order number");
        Integer orderDateCol = col.get("order date");
        Integer statusCol = col.get("status");
        // Same mismatch as orderNumCol/chassisCol above - export writes
        // "Order Type", not "Type".
        Integer typeCol = firstMatch(col, "type", "order type");
        Integer subTypeCol = col.get("sub type");
        Integer accountCol = col.get("account");
        Integer billingAccountCol = col.get("billing account");
        // Same problem as orderNumCol - export writes "Chassis No".
        Integer chassisCol = firstMatch(col, "chassis #", "chassis no");
        Integer salesExecCol = col.get("sales executive");
        Integer teamCol = col.get("team");
        // See OtcSale.active/OtcSale.closed's own comment - these two columns
        // are read correctly here, but are a known constant/unreliable field
        // in the real source data itself (audit_findings.md Medium #32),
        // not something to "fix" in this importer.
        Integer activeCol = col.get("active");
        Integer closedCol = col.get("closed");
        // These 3 currency columns were previously an exact-name-only
        // col.get(...) lookup and came back null for every real upload
        // (100% of live rows ended up 0 for all three - see
        // audit_findings.md Critical #6), silently defaulting through
        // TsvUtils.parseCurrency(null) -> 0.0 with no indication anything
        // was wrong. Widened to firstMatch() with plausible real-world
        // header variants, same pattern as every other *ExcelService in
        // this app - and see the columnWarnings block below, which now
        // surfaces it loudly in the upload result if even this widened
        // set still doesn't match a future real file, instead of quietly
        // repeating the same silent-zero failure.
        Integer orderValueCol = firstMatch(col, "order value", "value", "order amount", "net value", "order amt");
        Integer totalPartsCol = firstMatch(col, "total parts amount", "parts amount", "total part amount", "total parts value");
        Integer partsTaxCol = firstMatch(col, "parts tax amount", "tax amount", "total tax amount", "parts tax");

        if (orderNumCol == null) columnWarnings.add("Order Number column not found in header row - every row in this upload will be skipped (Order Number is required).");
        if (orderValueCol == null) columnWarnings.add("Order Value column not found in header row - order value defaulted to 0 for every row in this upload.");
        if (totalPartsCol == null) columnWarnings.add("Total Parts Amount column not found in header row - parts amount defaulted to 0 for every row in this upload.");
        if (partsTaxCol == null) columnWarnings.add("Parts Tax Amount column not found in header row - parts tax defaulted to 0 for every row in this upload.");

        for (int r = 1; r < table.size(); r++) {

            List<String> fields = table.get(r);
            int rowNumber = r + 1;

            String orderNumber = get(fields, orderNumCol);

            if (orderNumber == null || orderNumber.isBlank()) {
                skippedRows.add("Row " + rowNumber + ": Missing Order #");
                continue;
            }

            OtcSale sale = new OtcSale();
            sale.setOrderNumber(orderNumber);
            sale.setOrderDate(get(fields, orderDateCol));
            sale.setStatus(get(fields, statusCol));
            sale.setOrderType(get(fields, typeCol));
            sale.setSubType(get(fields, subTypeCol));
            sale.setAccount(get(fields, accountCol));
            sale.setBillingAccount(get(fields, billingAccountCol));
            sale.setChassisNo(get(fields, chassisCol));
            sale.setSalesExecutive(get(fields, salesExecCol));
            sale.setTeam(get(fields, teamCol));
            sale.setActive(get(fields, activeCol));
            sale.setClosed(get(fields, closedCol));
            sale.setOrderValue(TsvUtils.parseCurrency(get(fields, orderValueCol)));
            sale.setTotalPartsAmount(TsvUtils.parseCurrency(get(fields, totalPartsCol)));
            sale.setPartsTaxAmount(TsvUtils.parseCurrency(get(fields, partsTaxCol)));
            sale.setBranch(deriveBranch(orderNumber));

            parsedByOrder.put(orderNumber, sale);
        }

        // Chunked so a very large file doesn't blow past Postgres/JDBC's
        // ~65,535 bind-parameter limit on a single IN (...) query.
        Map<String, OtcSale> existingByOrder = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(new ArrayList<>(parsedByOrder.keySet()), 5000)) {
            for (OtcSale e : otcSaleRepository.findByOrderNumberIn(batch)) {
                existingByOrder.put(e.getOrderNumber(), e);
            }
        }

        List<OtcSale> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (OtcSale parsed : parsedByOrder.values()) {

            OtcSale existingSale = existingByOrder.get(parsed.getOrderNumber());

            if (existingSale == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            boolean anyFieldChanged =
                    !Objects.equals(existingSale.getOrderDate(), parsed.getOrderDate())
                    || !Objects.equals(existingSale.getStatus(), parsed.getStatus())
                    || !Objects.equals(existingSale.getOrderType(), parsed.getOrderType())
                    || !Objects.equals(existingSale.getSubType(), parsed.getSubType())
                    || !Objects.equals(existingSale.getAccount(), parsed.getAccount())
                    || !Objects.equals(existingSale.getBillingAccount(), parsed.getBillingAccount())
                    || !Objects.equals(existingSale.getChassisNo(), parsed.getChassisNo())
                    || !Objects.equals(existingSale.getSalesExecutive(), parsed.getSalesExecutive())
                    || !Objects.equals(existingSale.getTeam(), parsed.getTeam())
                    || !Objects.equals(existingSale.getActive(), parsed.getActive())
                    || !Objects.equals(existingSale.getClosed(), parsed.getClosed())
                    || !Objects.equals(existingSale.getOrderValue(), parsed.getOrderValue())
                    || !Objects.equals(existingSale.getTotalPartsAmount(), parsed.getTotalPartsAmount())
                    || !Objects.equals(existingSale.getPartsTaxAmount(), parsed.getPartsTaxAmount())
                    || !Objects.equals(existingSale.getBranch(), parsed.getBranch());

            if (!anyFieldChanged) {
                unchangedCount++;
                continue;
            }

            existingSale.setOrderDate(parsed.getOrderDate());
            existingSale.setStatus(parsed.getStatus());
            existingSale.setOrderType(parsed.getOrderType());
            existingSale.setSubType(parsed.getSubType());
            existingSale.setAccount(parsed.getAccount());
            existingSale.setBillingAccount(parsed.getBillingAccount());
            existingSale.setChassisNo(parsed.getChassisNo());
            existingSale.setSalesExecutive(parsed.getSalesExecutive());
            existingSale.setTeam(parsed.getTeam());
            existingSale.setActive(parsed.getActive());
            existingSale.setClosed(parsed.getClosed());
            existingSale.setOrderValue(parsed.getOrderValue());
            existingSale.setTotalPartsAmount(parsed.getTotalPartsAmount());
            existingSale.setPartsTaxAmount(parsed.getPartsTaxAmount());
            existingSale.setBranch(parsed.getBranch());

            toSave.add(existingSale);
            updatedCount++;
        }

        otcSaleRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByOrder.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("columnWarnings", columnWarnings);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged OTC orders.");

        return result;
    }

    // Accepts both the real UTF-16 tab-delimited portal export and a real
    // .xlsx (this app's own re-export, or a genuine Excel file) - tries
    // Excel first via Apache POI, falls back to delimited text (auto-
    // detecting charset/delimiter) if POI can't recognize the format. Same
    // pattern as WarrantyExcelService.readTable().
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
            // only path back into currency fields like Order Value, which
            // are real fractional amounts - truncating them on reimport of
            // this app's own export would silently drop the cents.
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

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    private String get(List<String> fields, Integer index) {
        if (index == null || index >= fields.size()) return null;
        String value = fields.get(index);
        return TsvUtils.blankToNull(value);
    }

    // Order # format: "OTC-<dealer code>-<branch code>-<year>-<seq>", e.g.
    // "OTC-ShrBsr-IP1-2627-001717". parts[1] is the constant dealer code -
    // the real branch code is parts[2], translated to a friendly city name.
    private String deriveBranch(String orderNumber) {
        if (orderNumber == null) return null;
        String[] parts = orderNumber.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }
}
