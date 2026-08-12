package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.entity.WarrantyClaim;
import com.invenlogic.workshopmis.entity.WarrantyClaimChangeLog;
import com.invenlogic.workshopmis.entity.WarrantyClaimSnapshot;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimChangeLogRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimRepository;
import com.invenlogic.workshopmis.repository.WarrantyClaimSnapshotRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class WarrantyExcelService {

    // See UploadBatch.entityType's own comment.
    private static final String ENTITY_TYPE = "WARRANTY_CLAIM";

    private final WarrantyClaimRepository warrantyClaimRepository;
    private final WarrantyClaimChangeLogRepository warrantyClaimChangeLogRepository;
    private final UploadBatchRepository uploadBatchRepository;
    private final WarrantyClaimSnapshotRepository warrantyClaimSnapshotRepository;

    public WarrantyExcelService(WarrantyClaimRepository warrantyClaimRepository,
                                 WarrantyClaimChangeLogRepository warrantyClaimChangeLogRepository,
                                 UploadBatchRepository uploadBatchRepository,
                                 WarrantyClaimSnapshotRepository warrantyClaimSnapshotRepository) {
        this.warrantyClaimRepository = warrantyClaimRepository;
        this.warrantyClaimChangeLogRepository = warrantyClaimChangeLogRepository;
        this.uploadBatchRepository = uploadBatchRepository;
        this.warrantyClaimSnapshotRepository = warrantyClaimSnapshotRepository;
    }

    // @Transactional (added alongside the Snapshot Viewer feature, 2026-08-07)
    // so the upsert, the change-log rows, the UploadBatch record, and the
    // full-table snapshot copy all commit together or not at all - without
    // this, a failure partway through (e.g. the snapshot copy) could leave a
    // batch whose change-log rows exist but whose UploadBatch/snapshot rows
    // don't, or vice versa.
    @Transactional
    public Map<String, Object> importWarranty(MultipartFile file) throws Exception {

        // Accept both real .xlsx/.xls files and plain delimited-text exports
        // (some "warranty claim data.xlsx" files turn out to actually be CSV/TSV
        // text saved with an .xlsx extension) - try Excel first, fall back to
        // delimited text if Apache POI can't recognize the format.
        List<List<String>> table = readTable(file.getBytes());

        if (table.isEmpty()) {
            throw new IllegalArgumentException("File is empty.");
        }

        Map<String, WarrantyClaim> parsedByKey = new LinkedHashMap<>();
        List<String> skippedRows = new ArrayList<>();

        // putIfAbsent (not put) - the real export has several header names
        // that appear TWICE (e.g. "Claim Type", "Claim Status", "Claim Number"
        // and "VCM Comments" each show up a second time later in the sheet), and
        // a plain put() would let the later occurrence silently overwrite the
        // index of the first, losing whichever one actually held the data.
        List<String> headerRow = table.get(0);
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String name = headerRow.get(i);
            if (name != null && !name.isBlank()) {
                col.putIfAbsent(name.trim().toLowerCase(), i);
            }
        }

        Integer jcCol = col.get("jc #");
        Integer advisorCol = col.get("service advisor id");
        Integer claimNumberCol = col.get("claim number");
        Integer claimStatusCol = col.get("claim status");
        Integer claimTypeCol = col.get("claim type");
        Integer labourWarrantyCol = col.get("labour amount-warranty");
        Integer partsWarrantyCol = col.get("parts amount-warranty");
        Integer settledCol = col.get("warranty claims amount settled");
        Integer settledByTmCol = col.get("amount settled by tm");
        Integer amcSettledLabourCol = col.get("amc settled labour amount");
        // "prwo number" (transposed letters) never matches the real header,
        // which is actually spelled "Prow Number" - added as a candidate.
        Integer prwoNumberCol = firstMatch(col, "prow number", "prwo number value", "pr/wo number", "pr wo number", "prwo number");
        Integer claimDateCol = col.get("claim date");
        Integer vcmCommentCol = firstMatch(col, "vcm comment", "vcm comments", "vcm remark", "vcm remarks");
        Integer claimSettledBySaleCol = firstMatch(col, "claim settled by sale", "claim settled by sales", "settled by sale", "settled by sales");
        Integer vehicleNumberCol = col.get("vehicle number");
        // This app's own "export current data" file (ExcelExportService.
        // exportWarrantyClaims()) has nowhere to persist the labour/parts or
        // settlement breakdown once summed on first import, so it writes the
        // already-summed totals directly under these headers instead. Accepted
        // as a fallback ONLY when the real breakdown columns above aren't
        // present, so a genuine business file (which never has these) is
        // unaffected either way.
        Integer claimAmountDirectCol = col.get("claim amount");
        Integer approvedAmountDirectCol = col.get("approved amount");
        Integer settledAmountDirectCol = col.get("settled amount");

        for (int r = 1; r < table.size(); r++) {

            List<String> row = table.get(r);

            String jcNumber = get(row, jcCol);
            String claimNumber = get(row, claimNumberCol);

            if ((jcNumber == null || jcNumber.isBlank()) && (claimNumber == null || claimNumber.isBlank())) {
                skippedRows.add("Row " + (r + 1) + ": Missing JC Number and Claim Number");
                continue;
            }

            double labourWarranty = parseNumber(get(row, labourWarrantyCol));
            double partsWarranty = parseNumber(get(row, partsWarrantyCol));
            double settled = parseNumber(get(row, settledCol));
            double settledByTm = parseNumber(get(row, settledByTmCol));
            double amcSettledLabour = parseNumber(get(row, amcSettledLabourCol));

            WarrantyClaim claim = new WarrantyClaim();
            claim.setJcNumber(jcNumber);
            claim.setClaimNumber(claimNumber);
            claim.setClaimStatus(get(row, claimStatusCol));
            claim.setClaimType(get(row, claimTypeCol));
            claim.setServiceAdvisor(get(row, advisorCol));
            claim.setBranch(deriveBranch(jcNumber));
            claim.setVehicleNumber(get(row, vehicleNumberCol));

            // Source export has no single "claim amount" / "approved amount"
            // column - it splits the claimed value across labour + parts
            // (warranty claims) or settlement columns (AMC claims). We total
            // whichever are populated so the dashboard's existing
            // claimAmount/settledAmount tiles stay meaningful. Fall back to the
            // direct total columns (this app's own export format) only when the
            // breakdown columns above are absent, so real business files keep
            // deriving from labour+parts exactly as before.
            boolean hasClaimBreakdown = labourWarrantyCol != null || partsWarrantyCol != null;
            boolean hasSettledBreakdown = settledCol != null || settledByTmCol != null || amcSettledLabourCol != null;
            double claimAmount = hasClaimBreakdown ? (labourWarranty + partsWarranty) : parseNumber(get(row, claimAmountDirectCol));
            double approvedAmount = hasClaimBreakdown ? (labourWarranty + partsWarranty) : parseNumber(get(row, approvedAmountDirectCol));
            double settledAmountValue = hasSettledBreakdown ? (settled + settledByTm + amcSettledLabour) : parseNumber(get(row, settledAmountDirectCol));
            claim.setClaimAmount(claimAmount);
            claim.setApprovedAmount(approvedAmount);
            claim.setSettledAmount(settledAmountValue);
            claim.setPrwoNumber(get(row, prwoNumberCol));
            claim.setClaimDate(get(row, claimDateCol));
            claim.setVcmComment(get(row, vcmCommentCol));
            claim.setClaimSettledBySale(get(row, claimSettledBySaleCol));

            String key = (claimNumber != null && !claimNumber.isBlank()) ? "CLM:" + claimNumber : "JC:" + jcNumber;
            parsedByKey.put(key, claim);
        }

        List<String> claimNumbers = new ArrayList<>();
        for (WarrantyClaim c : parsedByKey.values()) {
            if (c.getClaimNumber() != null && !c.getClaimNumber().isBlank()) {
                claimNumbers.add(c.getClaimNumber());
            }
        }
        // Chunked so a very large file doesn't blow past Postgres/JDBC's
        // ~65,535 bind-parameter limit on a single IN (...) query.
        //
        // Deterministic tie-break (lowest id wins) when more than one
        // physical row shares the same claim number - real data has several
        // hundred duplicated claim numbers from a past bad re-upload, and a
        // plain last-write-wins put() picked whichever duplicate Postgres
        // happened to return last for a given IN (...) query - not
        // guaranteed stable across separate uploads/requests. That let two
        // consecutive uploads match a DIFFERENT duplicate of the same claim,
        // so "Old Value" in the change log could show blank even when a
        // real prior value existed on whichever duplicate got matched last
        // time (same root cause fixed in SpareConsumptionExcelService -
        // see its own comment). merge() makes the choice independent of
        // query return order.
        Map<String, WarrantyClaim> existingByClaim = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(claimNumbers, 5000)) {
            for (WarrantyClaim e : warrantyClaimRepository.findByClaimNumberIn(batch)) {
                existingByClaim.merge(e.getClaimNumber(), e, (a, b) -> a.getId() <= b.getId() ? a : b);
            }
        }

        // Fallback lookup for rows with a blank Claim Number (~7% of the
        // table - a claim genuinely doesn't have one yet at some stage of
        // its lifecycle). findByClaimNumberIn above can never match these
        // (there's no claim number to match on), so before this fix every
        // re-upload of one of these rows was unconditionally inserted again
        // as a brand-new duplicate instead of updating the existing one -
        // see WarrantyClaimHistoryController's own comment for the same
        // "fall back to JC Number" convention used elsewhere for this
        // subset. Only matches an existing row whose OWN Claim Number is
        // ALSO blank (filtered below), so a blank-Claim-Number row in this
        // upload can never accidentally attach to/overwrite an already-
        // claim-numbered row that merely happens to share the same JC
        // Number.
        List<String> jcNumbersForBlankClaim = new ArrayList<>();
        for (WarrantyClaim c : parsedByKey.values()) {
            if ((c.getClaimNumber() == null || c.getClaimNumber().isBlank())
                    && c.getJcNumber() != null && !c.getJcNumber().isBlank()) {
                jcNumbersForBlankClaim.add(c.getJcNumber());
            }
        }
        Map<String, WarrantyClaim> existingByJc = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(jcNumbersForBlankClaim, 5000)) {
            for (WarrantyClaim e : warrantyClaimRepository.findByJcNumberIn(batch)) {
                if (e.getClaimNumber() != null && !e.getClaimNumber().isBlank()) continue;
                existingByJc.merge(e.getJcNumber(), e, (a, b) -> a.getId() <= b.getId() ? a : b);
            }
        }

        List<WarrantyClaim> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        // One id per call, and one shared "observed at" timestamp for every
        // row this same upload touches - see WarrantyClaimChangeLog's own
        // comment for why (this app only ever sees periodic snapshot
        // exports, not a live feed, so "when did this change" really means
        // "which upload first showed it").
        String uploadBatchId = UUID.randomUUID().toString();
        LocalDateTime importedAt = LocalDateTime.now();
        List<WarrantyClaimChangeLog> changeLogEntries = new ArrayList<>();

        for (WarrantyClaim parsed : parsedByKey.values()) {

            WarrantyClaim existingClaim = parsed.getClaimNumber() != null
                    ? existingByClaim.get(parsed.getClaimNumber())
                    : existingByJc.get(parsed.getJcNumber());

            if (existingClaim == null) {
                toSave.add(parsed);
                newCount++;
                // Baseline entries for a brand-new claim - oldValue is null
                // (nothing to compare against yet), so these mark the
                // starting point later history/discrepancy queries walk
                // forward from.
                logFieldChange(changeLogEntries, parsed, "claimStatus", null, parsed.getClaimStatus(), importedAt, uploadBatchId);
                logFieldChange(changeLogEntries, parsed, "claimAmount", null, formatAmount(parsed.getClaimAmount()), importedAt, uploadBatchId);
                logFieldChange(changeLogEntries, parsed, "approvedAmount", null, formatAmount(parsed.getApprovedAmount()), importedAt, uploadBatchId);
                logFieldChange(changeLogEntries, parsed, "settledAmount", null, formatAmount(parsed.getSettledAmount()), importedAt, uploadBatchId);
                continue;
            }

            boolean changed = !Objects.equals(existingClaim.getJcNumber(), parsed.getJcNumber())
                    // Covers the JC-Number-matched (blank-Claim-Number) case
                    // above: once a claim that previously had no Claim
                    // Number is finally assigned one in a later upload, that
                    // assignment must itself count as a change so it
                    // actually persists below - otherwise the claim would
                    // stay permanently blank-Claim-Number in the DB even
                    // after the source data supplied a real one, and the
                    // very next upload would go back to matching it via
                    // Claim Number... which would fail (no row has it yet)
                    // and insert a duplicate instead of finishing the
                    // handoff.
                    || !Objects.equals(existingClaim.getClaimNumber(), parsed.getClaimNumber())
                    || !Objects.equals(existingClaim.getClaimStatus(), parsed.getClaimStatus())
                    || !Objects.equals(existingClaim.getServiceAdvisor(), parsed.getServiceAdvisor())
                    || !Objects.equals(existingClaim.getBranch(), parsed.getBranch())
                    || !Objects.equals(existingClaim.getClaimAmount(), parsed.getClaimAmount())
                    || !Objects.equals(existingClaim.getApprovedAmount(), parsed.getApprovedAmount())
                    || !Objects.equals(existingClaim.getSettledAmount(), parsed.getSettledAmount())
                    || !Objects.equals(existingClaim.getPrwoNumber(), parsed.getPrwoNumber())
                    || !Objects.equals(existingClaim.getClaimDate(), parsed.getClaimDate())
                    || !Objects.equals(existingClaim.getVcmComment(), parsed.getVcmComment())
                    || !Objects.equals(existingClaim.getClaimSettledBySale(), parsed.getClaimSettledBySale())
                    || !Objects.equals(existingClaim.getClaimType(), parsed.getClaimType())
                    || !Objects.equals(existingClaim.getVehicleNumber(), parsed.getVehicleNumber());

            if (!changed) {
                unchangedCount++;
                continue;
            }

            // Logged from the OLD getters before the mutations below overwrite
            // them - only claimStatus/claimAmount/approvedAmount/settledAmount
            // are tracked (per business request), not every field `changed`
            // above covers (e.g. vcmComment/prwoNumber aren't claim-integrity-
            // relevant the way status/amounts are).
            logFieldChange(changeLogEntries, parsed, "claimStatus", existingClaim.getClaimStatus(), parsed.getClaimStatus(), importedAt, uploadBatchId);
            logFieldChange(changeLogEntries, parsed, "claimAmount", formatAmount(existingClaim.getClaimAmount()), formatAmount(parsed.getClaimAmount()), importedAt, uploadBatchId);
            logFieldChange(changeLogEntries, parsed, "approvedAmount", formatAmount(existingClaim.getApprovedAmount()), formatAmount(parsed.getApprovedAmount()), importedAt, uploadBatchId);
            logFieldChange(changeLogEntries, parsed, "settledAmount", formatAmount(existingClaim.getSettledAmount()), formatAmount(parsed.getSettledAmount()), importedAt, uploadBatchId);

            existingClaim.setJcNumber(parsed.getJcNumber());
            existingClaim.setClaimNumber(parsed.getClaimNumber());
            existingClaim.setClaimStatus(parsed.getClaimStatus());
            existingClaim.setServiceAdvisor(parsed.getServiceAdvisor());
            existingClaim.setBranch(parsed.getBranch());
            existingClaim.setClaimAmount(parsed.getClaimAmount());
            existingClaim.setApprovedAmount(parsed.getApprovedAmount());
            existingClaim.setSettledAmount(parsed.getSettledAmount());
            existingClaim.setPrwoNumber(parsed.getPrwoNumber());
            existingClaim.setClaimDate(parsed.getClaimDate());
            existingClaim.setVcmComment(parsed.getVcmComment());
            existingClaim.setClaimSettledBySale(parsed.getClaimSettledBySale());
            existingClaim.setClaimType(parsed.getClaimType());
            existingClaim.setVehicleNumber(parsed.getVehicleNumber());

            toSave.add(existingClaim);
            updatedCount++;
        }

        warrantyClaimRepository.saveAll(toSave);
        warrantyClaimChangeLogRepository.saveAll(changeLogEntries);

        // Snapshot Viewer (requirement #2, 2026-08-07) - a first-class
        // UploadBatch record (reusing this same uploadBatchId as its
        // batchUuid, so it stays correlated with the change-log rows above),
        // then a full copy of every warranty_claim row AFTER this upload's
        // own upserts have landed. findAll() here (not toSave/parsedByKey)
        // deliberately captures the WHOLE table, including rows this upload
        // never touched - "the complete dataset as it existed after that
        // upload" means every row, not just the delta.
        UploadBatch batch = new UploadBatch();
        batch.setEntityType(ENTITY_TYPE);
        batch.setBatchUuid(uploadBatchId);
        batch.setUploadedAt(importedAt);
        batch.setOriginalFilename(file.getOriginalFilename());
        batch.setNewCount(newCount);
        batch.setUpdatedCount(updatedCount);
        batch.setUnchangedCount(unchangedCount);
        List<WarrantyClaim> allCurrent = warrantyClaimRepository.findAll();
        batch.setRowCount(allCurrent.size());
        batch = uploadBatchRepository.save(batch);

        List<WarrantyClaimSnapshot> snapshotRows = new ArrayList<>(allCurrent.size());
        for (WarrantyClaim c : allCurrent) {
            snapshotRows.add(WarrantyClaimSnapshot.fromLive(c, batch.getId()));
        }
        warrantyClaimSnapshotRepository.saveAll(snapshotRows);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByKey.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Warranty Claims.");
        result.put("uploadBatchId", batch.getId());

        return result;
    }

    // Only queues a row when the two values actually differ (including the
    // null-vs-null "brand new claim, field was already blank" case, which
    // correctly produces no history row since there's no real transition).
    private void logFieldChange(List<WarrantyClaimChangeLog> entries, WarrantyClaim parsed, String fieldName,
                                 String oldValue, String newValue, LocalDateTime changedAt, String uploadBatchId) {
        if (Objects.equals(oldValue, newValue)) return;
        WarrantyClaimChangeLog entry = new WarrantyClaimChangeLog();
        entry.setClaimNumber(parsed.getClaimNumber());
        entry.setJcNumber(parsed.getJcNumber());
        entry.setFieldName(fieldName);
        entry.setOldValue(oldValue);
        entry.setNewValue(newValue);
        entry.setChangedAt(changedAt);
        entry.setUploadBatchId(uploadBatchId);
        entry.setIsReviewed(false); // explicit on every new row - see the field's own comment on WarrantyClaimChangeLog for why existing historical rows are left null instead of backfilled
        entries.add(entry);
    }

    private String formatAmount(Double value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * Reads the uploaded file into a uniform table (list of rows, each a list
     * of cell strings; row 0 is the header). Tries Apache POI (.xlsx/.xls)
     * first; if that fails because the bytes aren't actually a spreadsheet,
     * falls back to treating it as delimited text (comma or tab, UTF-8 or
     * UTF-16 - auto-detected).
     */
    private List<List<String>> readTable(byte[] bytes) throws Exception {
        try {
            return readAsExcel(bytes);
        } catch (Exception excelError) {
            try {
                return readAsDelimitedText(bytes);
            } catch (Exception textError) {
                // Neither worked - surface the original Excel error, it's the
                // more informative one for a file that's supposed to be .xlsx.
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

    private String get(List<String> row, Integer index) {
        if (index == null || index >= row.size()) return null;
        String value = row.get(index);
        return (value == null || value.isBlank()) ? null : value;
    }

    private double parseNumber(String value) {
        if (value == null || value.isBlank()) return 0.0;
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return TsvUtils.parseCurrency(value);
        }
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
            if (cell.getCellType() == CellType.NUMERIC) return String.valueOf(cell.getNumericCellValue());
            if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }
}
