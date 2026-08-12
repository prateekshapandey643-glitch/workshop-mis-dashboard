package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCardInvoice;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class JobCardInvoiceExcelService {

    private final JobCardInvoiceRepository jobCardInvoiceRepository;

    public JobCardInvoiceExcelService(JobCardInvoiceRepository jobCardInvoiceRepository) {
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
    }

    public Map<String, Object> importInvoices(MultipartFile file) throws Exception {

        Map<String, JobCardInvoice> parsedByKey = new LinkedHashMap<>();
        List<String> skippedRows = new ArrayList<>();
        List<String> columnWarnings = new ArrayList<>();
        int rowNumber = 1;

        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                throw new IllegalArgumentException("Excel sheet is empty.");
            }

            // putIfAbsent (not put) - the real export has a few header names
            // that appear TWICE (e.g. two "Invoice Status" columns, two
            // "Invoice Date" columns), and a plain put() would let the later
            // occurrence silently overwrite the index of the first, losing
            // whichever one actually held the data being looked for.
            Row headerRow = rowIterator.next();
            Map<String, Integer> col = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = getCellValue(cell);
                if (name != null && !name.isBlank()) {
                    col.putIfAbsent(name.trim().toLowerCase(), cell.getColumnIndex());
                }
            }

            // "jc #" was exact-match-only - the app's own export writes
            // "JC Number" (this entity's natural fallback key when Invoice
            // Number is blank, and always used to derive branch), so it
            // parsed as null on every reimport, which then nulled out
            // jcNumber/branch on real matched rows instead of just leaving
            // them unpopulated - see audit_findings.md Critical #14.
            Integer jcCol = firstMatch(col, "jc #", "jc number");
            Integer openDateCol = col.get("job card created date");
            Integer closedDateCol = col.get("job card closed date");
            Integer statusCol = col.get("status");
            Integer serviceTypeCol = col.get("service type");
            Integer advisorCol = col.get("service advisor id");
            // Same problem as jcCol above - export writes "Vehicle Number".
            Integer vehicleCol = firstMatch(col, "veh registration no", "vehicle number");
            Integer invoiceTypeCol = col.get("invoice type");
            Integer invoiceStatusCol = col.get("invoice status");
            Integer invoiceDateCol = col.get("invoice date");
            Integer invoiceNumberCol = col.get("invoice number");
            Integer invoiceCancelledDateCol = col.get("invoice cancelled date");
            Integer totalInvoicedCol = col.get("total invoiced amount");
            Integer totalTaxCol = col.get("total tax");
            Integer totalLabourCol = col.get("total labour");
            Integer paidLabourCol = col.get("paid labour");
            Integer invoicedLabourCol = col.get("invoiced labour");
            // Was an exact-match-only lookup on "spares amount" (plural) -
            // its sibling column right below, "labour amount", is singular,
            // and so is the export's own header ("Spare Amount" - see
            // ExcelExportService.exportJobCardInvoice()). That plural/
            // singular mismatch is why spare_amount is 0 for every one of
            // 26,383 real rows with no error surfaced - see
            // audit_findings.md Critical #8. Widened to firstMatch(),
            // singular first since it matches both the sibling column's own
            // convention and the export header, plural kept as a fallback.
            Integer spareAmountCol = firstMatch(col, "spare amount", "spares amount");
            Integer labourAmountCol = col.get("labour amount");
            Integer chassisCol = col.get("chassis no");
            Integer claimTypeCol = col.get("claim type");

            if (spareAmountCol == null) {
                columnWarnings.add("Spare Amount column not found in header row - defaulted to 0 for every row in this upload.");
            }
            if (jcCol == null) {
                columnWarnings.add("JC Number column not found in header row - jcNumber (and branch, derived from it) left null for every row in this upload.");
            }
            if (vehicleCol == null) {
                columnWarnings.add("Vehicle Number column not found in header row - left blank for every row in this upload.");
            }

            while (rowIterator.hasNext()) {

                Row row = rowIterator.next();
                rowNumber++;

                String jcNumber = jcCol != null ? getCellValue(row.getCell(jcCol)) : null;
                String invoiceNumber = invoiceNumberCol != null ? getCellValue(row.getCell(invoiceNumberCol)) : null;

                if ((jcNumber == null || jcNumber.isBlank()) && (invoiceNumber == null || invoiceNumber.isBlank())) {
                    skippedRows.add("Row " + rowNumber + ": Missing JC Number and Invoice Number");
                    continue;
                }

                JobCardInvoice inv = new JobCardInvoice();
                inv.setJcNumber(jcNumber);
                inv.setInvoiceNumber(invoiceNumber);
                inv.setStatus(statusCol != null ? getCellValue(row.getCell(statusCol)) : null);
                inv.setServiceType(serviceTypeCol != null ? getCellValue(row.getCell(serviceTypeCol)) : null);
                inv.setServiceAdvisorId(advisorCol != null ? getCellValue(row.getCell(advisorCol)) : null);
                inv.setVehicleNumber(vehicleCol != null ? getCellValue(row.getCell(vehicleCol)) : null);
                inv.setInvoiceType(invoiceTypeCol != null ? getCellValue(row.getCell(invoiceTypeCol)) : null);
                inv.setInvoiceStatus(invoiceStatusCol != null ? getCellValue(row.getCell(invoiceStatusCol)) : null);
                inv.setInvoiceDate(invoiceDateCol != null ? parseDate(row.getCell(invoiceDateCol)) : null);
                inv.setInvoiceCancelledDate(invoiceCancelledDateCol != null ? parseDate(row.getCell(invoiceCancelledDateCol)) : null);
                inv.setTotalInvoicedAmount(totalInvoicedCol != null ? getNumericValue(row.getCell(totalInvoicedCol)) : 0.0);
                inv.setTotalTax(totalTaxCol != null ? getNumericValue(row.getCell(totalTaxCol)) : 0.0);
                inv.setTotalLabour(totalLabourCol != null ? getNumericValue(row.getCell(totalLabourCol)) : 0.0);
                inv.setPaidLabour(paidLabourCol != null ? getNumericValue(row.getCell(paidLabourCol)) : 0.0);
                inv.setInvoicedLabour(invoicedLabourCol != null ? getNumericValue(row.getCell(invoicedLabourCol)) : 0.0);
                inv.setSpareAmount(spareAmountCol != null ? getNumericValue(row.getCell(spareAmountCol)) : 0.0);
                inv.setLabourAmount(labourAmountCol != null ? getNumericValue(row.getCell(labourAmountCol)) : 0.0);
                inv.setChassisNo(chassisCol != null ? getCellValue(row.getCell(chassisCol)) : null);
                inv.setClaimType(claimTypeCol != null ? getCellValue(row.getCell(claimTypeCol)) : null);
                inv.setOpenDate(openDateCol != null ? parseDate(row.getCell(openDateCol)) : null);
                inv.setClosedDate(closedDateCol != null ? parseDate(row.getCell(closedDateCol)) : null);
                inv.setBranch(deriveBranch(jcNumber));

                String key = (invoiceNumber != null && !invoiceNumber.isBlank()) ? "INV:" + invoiceNumber : "JC:" + jcNumber;
                parsedByKey.put(key, inv);
            }
        }

        // Batch-fetch existing rows by invoice number so a re-upload updates in
        // place instead of duplicating.
        List<String> invoiceNumbers = new ArrayList<>();
        for (JobCardInvoice inv : parsedByKey.values()) {
            if (inv.getInvoiceNumber() != null && !inv.getInvoiceNumber().isBlank()) {
                invoiceNumbers.add(inv.getInvoiceNumber());
            }
        }
        // Chunked so a very large file (tens of thousands of invoice numbers)
        // doesn't blow past Postgres/JDBC's ~65,535 bind-parameter limit on a
        // single IN (...) query.
        Map<String, JobCardInvoice> existingByInvoice = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(invoiceNumbers, 5000)) {
            for (JobCardInvoice e : jobCardInvoiceRepository.findByInvoiceNumberIn(batch)) {
                existingByInvoice.put(e.getInvoiceNumber(), e);
            }
        }

        List<JobCardInvoice> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (JobCardInvoice parsed : parsedByKey.values()) {

            JobCardInvoice existingInv = parsed.getInvoiceNumber() != null
                    ? existingByInvoice.get(parsed.getInvoiceNumber())
                    : null;

            if (existingInv == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            boolean anyFieldChanged =
                    !Objects.equals(existingInv.getJcNumber(), parsed.getJcNumber())
                    || !Objects.equals(existingInv.getStatus(), parsed.getStatus())
                    || !Objects.equals(existingInv.getServiceType(), parsed.getServiceType())
                    || !Objects.equals(existingInv.getServiceAdvisorId(), parsed.getServiceAdvisorId())
                    || !Objects.equals(existingInv.getVehicleNumber(), parsed.getVehicleNumber())
                    || !Objects.equals(existingInv.getInvoiceType(), parsed.getInvoiceType())
                    || !Objects.equals(existingInv.getInvoiceStatus(), parsed.getInvoiceStatus())
                    || !Objects.equals(existingInv.getInvoiceDate(), parsed.getInvoiceDate())
                    || !Objects.equals(existingInv.getInvoiceCancelledDate(), parsed.getInvoiceCancelledDate())
                    || !Objects.equals(existingInv.getTotalInvoicedAmount(), parsed.getTotalInvoicedAmount())
                    || !Objects.equals(existingInv.getTotalTax(), parsed.getTotalTax())
                    || !Objects.equals(existingInv.getTotalLabour(), parsed.getTotalLabour())
                    || !Objects.equals(existingInv.getPaidLabour(), parsed.getPaidLabour())
                    || !Objects.equals(existingInv.getInvoicedLabour(), parsed.getInvoicedLabour())
                    || !Objects.equals(existingInv.getSpareAmount(), parsed.getSpareAmount())
                    || !Objects.equals(existingInv.getLabourAmount(), parsed.getLabourAmount())
                    || !Objects.equals(existingInv.getChassisNo(), parsed.getChassisNo())
                    || !Objects.equals(existingInv.getClaimType(), parsed.getClaimType())
                    || !Objects.equals(existingInv.getOpenDate(), parsed.getOpenDate())
                    || !Objects.equals(existingInv.getClosedDate(), parsed.getClosedDate())
                    || !Objects.equals(existingInv.getBranch(), parsed.getBranch());

            if (!anyFieldChanged) {
                unchangedCount++;
                continue;
            }

            existingInv.setJcNumber(parsed.getJcNumber());
            existingInv.setStatus(parsed.getStatus());
            existingInv.setServiceType(parsed.getServiceType());
            existingInv.setServiceAdvisorId(parsed.getServiceAdvisorId());
            existingInv.setVehicleNumber(parsed.getVehicleNumber());
            existingInv.setInvoiceType(parsed.getInvoiceType());
            existingInv.setInvoiceStatus(parsed.getInvoiceStatus());
            existingInv.setInvoiceDate(parsed.getInvoiceDate());
            existingInv.setInvoiceCancelledDate(parsed.getInvoiceCancelledDate());
            existingInv.setTotalInvoicedAmount(parsed.getTotalInvoicedAmount());
            existingInv.setTotalTax(parsed.getTotalTax());
            existingInv.setTotalLabour(parsed.getTotalLabour());
            existingInv.setPaidLabour(parsed.getPaidLabour());
            existingInv.setInvoicedLabour(parsed.getInvoicedLabour());
            existingInv.setSpareAmount(parsed.getSpareAmount());
            existingInv.setLabourAmount(parsed.getLabourAmount());
            existingInv.setChassisNo(parsed.getChassisNo());
            existingInv.setClaimType(parsed.getClaimType());
            existingInv.setOpenDate(parsed.getOpenDate());
            existingInv.setClosedDate(parsed.getClosedDate());
            existingInv.setBranch(parsed.getBranch());

            toSave.add(existingInv);
            updatedCount++;
        }

        jobCardInvoiceRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByKey.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("columnWarnings", columnWarnings);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Job Card Invoices.");

        return result;
    }

    // See JobCardExcelService.deriveBranch() for why this is parts[2], not parts[1].
    private String deriveBranch(String jcNumber) {
        if (jcNumber == null) return null;
        String[] parts = jcNumber.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue().trim();
            if (cell.getCellType() == CellType.NUMERIC) return String.valueOf((long) cell.getNumericCellValue());
            if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    private double getNumericValue(Cell cell) {
        if (cell == null) return 0.0;
        try {
            if (cell.getCellType() == CellType.NUMERIC) return cell.getNumericCellValue();
            String value = getCellValue(cell);
            return value == null || value.isBlank() ? 0.0 : Double.parseDouble(value);
        } catch (Exception e) {
            return 0.0;
        }
    }

    private LocalDate parseDate(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            }
            String value = getCellValue(cell);
            if (value == null || value.isBlank()) return null;
            return LocalDate.parse(value);
        } catch (Exception e) {
            return null;
        }
    }
}
