package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.DateUtil;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class JobCardExcelService {

    private final JobCardRepository jobCardRepository;

    public JobCardExcelService(JobCardRepository jobCardRepository) {
        this.jobCardRepository = jobCardRepository;
    }

    public Map<String, Object> importJobCards(MultipartFile file) throws Exception {

        // Parsed rows, keyed by JC Number so a duplicate JC# further down the same
        // file simply overwrites the earlier one instead of creating two records.
        Map<String, JobCard> parsedByJc = new java.util.LinkedHashMap<>();
        List<String> skippedRows = new ArrayList<>();
        List<String> columnWarnings = new ArrayList<>();
        int rowNumber = 1;

        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = workbook.getSheetAt(0);
            java.util.Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                throw new IllegalArgumentException("Excel sheet is empty.");
            }

            // Build a header-name -> column-index map so this keeps working even if
            // columns get reordered/added in future exports, instead of relying on
            // fixed positions.
            Row headerRow = rowIterator.next();
            Map<String, Integer> col = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = getCellValue(cell);
                if (name != null && !name.isBlank()) {
                    col.put(name.trim().toLowerCase(), cell.getColumnIndex());
                }
            }

            // jc #/service advisor id/veh registration no/job card delay
            // reason were exact-match-only - this app's own export writes
            // "JC Number"/"Service Advisor"/"Vehicle Number"/"Delay Reason"
            // instead. Since JC Number is the SOLE required key here (no
            // Invoice-Number-style fallback), that mismatch alone made every
            // row in a reimport of this export get skipped as "Missing JC
            // Number" - 0 rows imported, no error surfaced. See
            // audit_findings.md Critical #15.
            Integer jcCol = firstMatch(col, "jc #", "jc number");
            Integer statusCol = col.get("status");
            Integer delayReasonCol = firstMatch(col, "job card delay reason", "delay reason");
            Integer serviceTypeCol = col.get("service type");
            Integer advisorCol = firstMatch(col, "service advisor id", "service advisor");
            Integer vehicleCol = firstMatch(col, "veh registration no", "vehicle number");
            Integer openDateCol = col.get("job card created date");
            Integer closedDateCol = firstMatch(col, "job card closed date", "jc closed date", "closed date");
            Integer extraChargeCol = firstMatch(col, "extra charge", "extra charges");
            Integer chassisCol = col.get("chassis no");
            Integer modelCol = col.get("model");
            Integer jobTypeCol = col.get("job type");
            Integer totalInvoicedCol = col.get("total invoiced amount");

            if (jcCol == null) columnWarnings.add("JC Number column not found in header row - every row in this upload will be skipped (JC Number is required).");
            if (advisorCol == null) columnWarnings.add("Service Advisor column not found in header row - left blank for every row in this upload.");
            if (vehicleCol == null) columnWarnings.add("Vehicle Number column not found in header row - left blank for every row in this upload.");
            if (delayReasonCol == null) columnWarnings.add("Delay Reason column not found in header row - left blank for every row in this upload.");

            while (rowIterator.hasNext()) {

                Row row = rowIterator.next();
                rowNumber++;

                String jcNumber = jcCol != null ? getCellValue(row.getCell(jcCol)) : null;

                // Skip rows without JC Number
                if (jcNumber == null || jcNumber.isBlank()) {
                    skippedRows.add("Row " + rowNumber + ": Missing JC Number");
                    continue;
                }

                JobCard jc = new JobCard();

                jc.setJcNumber(jcNumber);
                jc.setVehicleNumber(vehicleCol != null ? getCellValue(row.getCell(vehicleCol)) : null);
                jc.setServiceAdvisor(advisorCol != null ? getCellValue(row.getCell(advisorCol)) : null);
                jc.setStatus(normalizeStatus(statusCol != null ? getCellValue(row.getCell(statusCol)) : null));
                jc.setServiceType(serviceTypeCol != null ? getCellValue(row.getCell(serviceTypeCol)) : null);
                jc.setDelayReason(delayReasonCol != null ? getCellValue(row.getCell(delayReasonCol)) : null);
                jc.setOpenDate(openDateCol != null ? parseDate(row.getCell(openDateCol)) : null);
                jc.setClosedDate(closedDateCol != null ? parseDate(row.getCell(closedDateCol)) : null);
                jc.setExtraCharge(extraChargeCol != null ? parseNumber(getCellValue(row.getCell(extraChargeCol))) : null);
                jc.setChassisNo(chassisCol != null ? getCellValue(row.getCell(chassisCol)) : null);
                jc.setModel(modelCol != null ? getCellValue(row.getCell(modelCol)) : null);
                jc.setJobType(jobTypeCol != null ? getCellValue(row.getCell(jobTypeCol)) : null);
                jc.setTotalInvoicedAmount(totalInvoicedCol != null ? parseNumber(getCellValue(row.getCell(totalInvoicedCol))) : null);

                // No explicit "Branch" column exists in this export - the JC Number
                // encodes it, e.g. "JC-ShrBsr-AA1-2425-000001" -> branch code "ShrBsr".
                jc.setBranch(deriveBranch(jcNumber));

                parsedByJc.put(jcNumber, jc);
            }
        }

        // Compare against what's already in the DB so a re-upload (today's file vs
        // yesterday's file) tells you what actually changed, instead of piling up
        // duplicate rows for the same JC Number.
        // Chunked so a very large file doesn't blow past Postgres/JDBC's
        // ~65,535 bind-parameter limit on a single IN (...) query.
        Map<String, JobCard> existingByJc = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(new ArrayList<>(parsedByJc.keySet()), 5000)) {
            for (JobCard e : jobCardRepository.findByJcNumberIn(batch)) {
                existingByJc.put(e.getJcNumber(), e);
            }
        }

        List<JobCard> toSave = new ArrayList<>();
        List<Map<String, Object>> statusChanges = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (JobCard parsed : parsedByJc.values()) {

            JobCard existingJc = existingByJc.get(parsed.getJcNumber());

            if (existingJc == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            String oldStatus = existingJc.getStatus();
            String newStatus = parsed.getStatus();
            boolean statusChanged = oldStatus == null
                    ? newStatus != null
                    : !oldStatus.equalsIgnoreCase(newStatus);

            boolean anyFieldChanged = statusChanged
                    || !safeEquals(existingJc.getVehicleNumber(), parsed.getVehicleNumber())
                    || !safeEquals(existingJc.getServiceAdvisor(), parsed.getServiceAdvisor())
                    || !safeEquals(existingJc.getServiceType(), parsed.getServiceType())
                    || !safeEquals(existingJc.getDelayReason(), parsed.getDelayReason())
                    || !safeEquals(existingJc.getOpenDate(), parsed.getOpenDate())
                    || !safeEquals(existingJc.getClosedDate(), parsed.getClosedDate())
                    || !safeEquals(existingJc.getExtraCharge(), parsed.getExtraCharge())
                    || !safeEquals(existingJc.getChassisNo(), parsed.getChassisNo())
                    || !safeEquals(existingJc.getModel(), parsed.getModel())
                    || !safeEquals(existingJc.getJobType(), parsed.getJobType())
                    || !safeEquals(existingJc.getTotalInvoicedAmount(), parsed.getTotalInvoicedAmount())
                    || !safeEquals(existingJc.getBranch(), parsed.getBranch());

            if (!anyFieldChanged) {
                unchangedCount++;
                continue;
            }

            existingJc.setVehicleNumber(parsed.getVehicleNumber());
            existingJc.setServiceAdvisor(parsed.getServiceAdvisor());
            existingJc.setStatus(newStatus);
            existingJc.setServiceType(parsed.getServiceType());
            existingJc.setDelayReason(parsed.getDelayReason());
            existingJc.setOpenDate(parsed.getOpenDate());
            existingJc.setClosedDate(parsed.getClosedDate());
            existingJc.setExtraCharge(parsed.getExtraCharge());
            existingJc.setChassisNo(parsed.getChassisNo());
            existingJc.setModel(parsed.getModel());
            existingJc.setJobType(parsed.getJobType());
            existingJc.setTotalInvoicedAmount(parsed.getTotalInvoicedAmount());
            existingJc.setBranch(parsed.getBranch());

            toSave.add(existingJc);
            updatedCount++;

            if (statusChanged) {
                Map<String, Object> change = new HashMap<>();
                change.put("jcNumber", parsed.getJcNumber());
                change.put("oldStatus", oldStatus);
                change.put("newStatus", newStatus);
                statusChanges.add(change);
            }
        }

        jobCardRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByJc.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("statusChangeCount", statusChanges.size());
        result.put("statusChanges", statusChanges.size() > 200
                ? statusChanges.subList(0, 200)
                : statusChanges);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("columnWarnings", columnWarnings);
        result.put("message",
                newCount + " new, " + updatedCount + " updated (" + statusChanges.size()
                        + " status changes), " + unchangedCount + " unchanged.");

        return result;
    }

    private boolean safeEquals(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    // The source export uses "Cancel" as the status text, but the rest of the
    // dashboard (tiles, drill-down, filters) was built around "Cancelled".
    // Normalize here so both agree.
    private String normalizeStatus(String status) {
        if (status == null) return null;
        String trimmed = status.trim();
        if (trimmed.equalsIgnoreCase("cancel")) return "Cancelled";
        return trimmed;
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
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

    // JC Number format: "JC-<dealer code>-<branch code>-<year>-<seq>", e.g.
    // "JC-ShrBsr-IP1-2425-000001". parts[1] ("ShrBsr") is a constant dealer
    // code shared by every branch - the actual branch code is parts[2]
    // ("IP1"), which we then translate to a friendly city name.
    private String deriveBranch(String jcNumber) {
        if (jcNumber == null) return null;
        String[] parts = jcNumber.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }

    private String getCellValue(Cell cell) {

        if (cell == null)
            return null;

        try {

            if (cell.getCellType() == CellType.STRING)
                return cell.getStringCellValue().trim();

            if (cell.getCellType() == CellType.NUMERIC)
                return String.valueOf((long) cell.getNumericCellValue());

            if (cell.getCellType() == CellType.BOOLEAN)
                return String.valueOf(cell.getBooleanCellValue());

            return cell.toString().trim();

        } catch (Exception e) {
            return null;
        }
    }

    private LocalDate parseDate(Cell cell) {

        if (cell == null)
            return null;

        try {

            // Excel Date Cell
            if (cell.getCellType() == CellType.NUMERIC
                    && DateUtil.isCellDateFormatted(cell)) {

                return cell.getDateCellValue()
                        .toInstant()
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate();
            }

            // Text Date (yyyy-MM-dd)
            String value = getCellValue(cell);

            if (value == null || value.isBlank())
                return null;

            return LocalDate.parse(value);

        } catch (Exception e) {

            return null;
        }
    }

}
