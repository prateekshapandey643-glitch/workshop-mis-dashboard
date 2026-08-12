package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.InvoiceCancel;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.*;

@Service
public class InvoiceCancelExcelService {

    private final InvoiceCancelRepository invoiceCancelRepository;

    public InvoiceCancelExcelService(InvoiceCancelRepository invoiceCancelRepository) {
        this.invoiceCancelRepository = invoiceCancelRepository;
    }

    public Map<String, Object> importInvoiceCancel(MultipartFile file) throws Exception {

        // Parsed rows, keyed by Invoice Number (falling back to JC Number when
        // Invoice Number is blank) - same "duplicate key later in the file
        // overwrites the earlier one" convention every other *ExcelService in
        // this app uses, via a LinkedHashMap.
        Map<String, InvoiceCancel> parsedByKey = new LinkedHashMap<>();
        List<String> skippedRows = new ArrayList<>();
        int rowNumber = 1;

        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                throw new IllegalArgumentException("Excel sheet is empty.");
            }

            // Build a header-name -> column-index map instead of relying on
            // fixed column positions. This importer used to read
            // row.getCell(0..4) positionally - the moment the real source
            // file's column order didn't match that hardcoded guess, every
            // row silently came out with JC Number/Invoice Number swapped
            // (or blank) and Branch/Service Advisor/Labour/Spare/Invoice
            // Amount were never read at all (only columns 0-4 were ever
            // touched). See audit_findings.md Critical #1.
            Row headerRow = rowIterator.next();
            Map<String, Integer> col = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = getCellValue(cell);
                if (name != null && !name.isBlank()) {
                    col.put(name.trim().toLowerCase(), cell.getColumnIndex());
                }
            }

            Integer jcCol = firstMatch(col, "jc number", "jc #");
            Integer invoiceCol = firstMatch(col, "invoice number", "invoice #", "invoice no");
            Integer reasonCol = firstMatch(col, "cancel reason", "reason", "reason for cancellation");
            Integer cancelledByCol = firstMatch(col, "cancelled by", "cancelled by user");
            Integer cancelDateCol = firstMatch(col, "cancel date", "cancelled date");
            Integer labourCol = firstMatch(col, "labour amount", "labour");
            Integer spareCol = firstMatch(col, "spare amount", "spares amount", "spare");
            Integer invoiceAmountCol = firstMatch(col, "invoice amount", "total invoice amount");
            Integer advisorCol = firstMatch(col, "service advisor", "service advisor id");

            while (rowIterator.hasNext()) {

                Row row = rowIterator.next();
                rowNumber++;

                String jcNumber = jcCol != null ? getCellValue(row.getCell(jcCol)) : null;
                String invoiceNumber = invoiceCol != null ? getCellValue(row.getCell(invoiceCol)) : null;

                // Skip only if BOTH identifiers are missing - same convention
                // Job Card Invoice's importer uses, since either one alone is
                // still enough to identify the row.
                if ((jcNumber == null || jcNumber.isBlank())
                        && (invoiceNumber == null || invoiceNumber.isBlank())) {
                    skippedRows.add("Row " + rowNumber + ": Missing JC Number and Invoice Number");
                    continue;
                }

                InvoiceCancel ic = new InvoiceCancel();
                ic.setJcNumber(jcNumber);
                ic.setInvoiceNumber(invoiceNumber);
                ic.setCancelReason(reasonCol != null ? getCellValue(row.getCell(reasonCol)) : null);
                ic.setCancelledBy(cancelledByCol != null ? getCellValue(row.getCell(cancelledByCol)) : null);
                ic.setCancelDate(cancelDateCol != null ? getCellValue(row.getCell(cancelDateCol)) : null);
                ic.setLabourAmount(labourCol != null ? parseNumber(getCellValue(row.getCell(labourCol))) : null);
                ic.setSpareAmount(spareCol != null ? parseNumber(getCellValue(row.getCell(spareCol))) : null);
                ic.setInvoiceAmount(invoiceAmountCol != null ? parseNumber(getCellValue(row.getCell(invoiceAmountCol))) : null);
                ic.setServiceAdvisor(advisorCol != null ? getCellValue(row.getCell(advisorCol)) : null);

                // Derived from the JC Number's 3rd hyphen segment, same as
                // every sibling importer (Job Card, Job Card Invoice, Spare
                // Consumption, OTC, Offtake, Warranty) - not trusted literally
                // from an exported/source Branch column, which is how the
                // ALL-CAPS location-dropdown bug happened elsewhere.
                ic.setBranch(deriveBranch(jcNumber));

                String key = (invoiceNumber != null && !invoiceNumber.isBlank())
                        ? "INV:" + invoiceNumber
                        : "JC:" + jcNumber;
                parsedByKey.put(key, ic);
            }
        }

        // Batch-fetch existing rows by invoice number so a re-upload updates
        // in place instead of duplicating - this importer previously had NO
        // upsert logic at all (see audit_findings.md Critical #2) and just
        // saveAll()'d a fresh batch of entities on every single upload.
        // Chunked so a very large file doesn't blow past Postgres/JDBC's
        // ~65,535 bind-parameter limit on one IN (...) query.
        List<String> invoiceNumbers = new ArrayList<>();
        for (InvoiceCancel ic : parsedByKey.values()) {
            if (ic.getInvoiceNumber() != null && !ic.getInvoiceNumber().isBlank()) {
                invoiceNumbers.add(ic.getInvoiceNumber());
            }
        }
        Map<String, InvoiceCancel> existingByInvoice = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(invoiceNumbers, 5000)) {
            for (InvoiceCancel e : invoiceCancelRepository.findByInvoiceNumberIn(batch)) {
                existingByInvoice.put(e.getInvoiceNumber(), e);
            }
        }

        List<InvoiceCancel> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (InvoiceCancel parsed : parsedByKey.values()) {

            InvoiceCancel existing = parsed.getInvoiceNumber() != null
                    ? existingByInvoice.get(parsed.getInvoiceNumber())
                    : null;

            if (existing == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            boolean anyFieldChanged =
                    !Objects.equals(existing.getJcNumber(), parsed.getJcNumber())
                    || !Objects.equals(existing.getCancelReason(), parsed.getCancelReason())
                    || !Objects.equals(existing.getCancelledBy(), parsed.getCancelledBy())
                    || !Objects.equals(existing.getCancelDate(), parsed.getCancelDate())
                    || !Objects.equals(existing.getLabourAmount(), parsed.getLabourAmount())
                    || !Objects.equals(existing.getSpareAmount(), parsed.getSpareAmount())
                    || !Objects.equals(existing.getInvoiceAmount(), parsed.getInvoiceAmount())
                    || !Objects.equals(existing.getServiceAdvisor(), parsed.getServiceAdvisor())
                    || !Objects.equals(existing.getBranch(), parsed.getBranch());

            if (!anyFieldChanged) {
                unchangedCount++;
                continue;
            }

            existing.setJcNumber(parsed.getJcNumber());
            existing.setCancelReason(parsed.getCancelReason());
            existing.setCancelledBy(parsed.getCancelledBy());
            existing.setCancelDate(parsed.getCancelDate());
            existing.setLabourAmount(parsed.getLabourAmount());
            existing.setSpareAmount(parsed.getSpareAmount());
            existing.setInvoiceAmount(parsed.getInvoiceAmount());
            existing.setServiceAdvisor(parsed.getServiceAdvisor());
            existing.setBranch(parsed.getBranch());

            toSave.add(existing);
            updatedCount++;
        }

        invoiceCancelRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByKey.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Invoice Cancel records.");

        return result;
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    // See JobCardExcelService.deriveBranch() for why this is parts[2], not parts[1].
    private String deriveBranch(String jcNumber) {
        if (jcNumber == null) return null;
        String[] parts = jcNumber.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue().trim();
            if (cell.getCellType() == CellType.NUMERIC) {
                // cancelDateCol used to fall straight into the plain-number
                // branch below with no date-awareness at all, storing the raw
                // Excel serial number (e.g. "46223.8007407407") as literal
                // text instead of a real date - same fix already applied in
                // SpareConsumptionExcelService/JobCardInvoiceExcelService/
                // JobCardExcelService for this exact Excel-numeric-date
                // problem. See audit_findings.md Medium #33.
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                // Not (long) cell.getNumericCellValue() - that silently
                // truncated real fractional amounts (same precision bug
                // already fixed in OtcSaleImportService/OfftakeImportService
                // - see audit_findings.md's own note on that).
                return String.valueOf(cell.getNumericCellValue());
            }
            if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    private Double parseNumber(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            String cleaned = value.replaceAll("[^0-9.\\-]", "");
            if (cleaned.isBlank() || cleaned.equals("-")) return null;
            try {
                return Double.parseDouble(cleaned);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }
}
