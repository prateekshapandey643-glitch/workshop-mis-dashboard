package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import com.invenlogic.workshopmis.entity.SpareConsumptionSnapshot;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.repository.SpareConsumptionChangeLogRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionSnapshotRepository;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SpareConsumptionExcelService {

    // See UploadBatch.entityType's own comment.
    private static final String ENTITY_TYPE = "SPARE_CONSUMPTION";

    private final SpareConsumptionRepository spareConsumptionRepository;
    private final SpareConsumptionChangeLogRepository spareConsumptionChangeLogRepository;
    private final UploadBatchRepository uploadBatchRepository;
    private final SpareConsumptionSnapshotRepository spareConsumptionSnapshotRepository;

    public SpareConsumptionExcelService(SpareConsumptionRepository spareConsumptionRepository,
                                         SpareConsumptionChangeLogRepository spareConsumptionChangeLogRepository,
                                         UploadBatchRepository uploadBatchRepository,
                                         SpareConsumptionSnapshotRepository spareConsumptionSnapshotRepository) {
        this.spareConsumptionRepository = spareConsumptionRepository;
        this.spareConsumptionChangeLogRepository = spareConsumptionChangeLogRepository;
        this.uploadBatchRepository = uploadBatchRepository;
        this.spareConsumptionSnapshotRepository = spareConsumptionSnapshotRepository;
    }

    // @Transactional - see WarrantyExcelService.importWarranty()'s own comment.
    @Transactional
    public Map<String, Object> importSpare(MultipartFile file) throws Exception {

        // Keyed by (Invoice Number, falling back to Order Number) + Part Number,
        // since one invoice/order can have multiple part lines - this natural key
        // lets a daily re-upload update existing lines instead of duplicating them.
        Map<String, SpareConsumption> parsedByKey = new LinkedHashMap<>();
        // Counts how many rows in THIS file have shared the same blank-Part-No
        // naturalKey so far - see the disambiguation applied where
        // parsedByKey.put() is called below.
        Map<String, Integer> blankPartOccurrence = new HashMap<>();
        List<String> skippedRows = new ArrayList<>();
        int rowNumber = 1;

        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                throw new IllegalArgumentException("Excel sheet is empty.");
            }

            // Header-name -> column-index map. This file is a per-line-item spare
            // parts invoice export: it has no "JC Number" column and no separate
            // labour figure, only a part "Value" and tax per line.
            Row headerRow = rowIterator.next();
            Map<String, Integer> col = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = getCellValue(cell);
                if (name != null && !name.isBlank()) {
                    col.put(name.trim().toLowerCase(), cell.getColumnIndex());
                }
            }

            Integer jcCol = col.get("jc number");
            Integer invoiceCol = col.get("invoice number");
            Integer orderNumberCol = col.get("order number");
            Integer partNumberCol = col.get("part no");
            Integer partDescCol = col.get("part desc");
            Integer billingTypeCol = col.get("billing type");
            Integer soldQtyCol = col.get("sold qty");
            // "spare amount" added as a candidate so reimporting this app's
            // own export (which writes that header) recovers the real value
            // instead of defaulting to 0 - see audit_findings.md Critical #13.
            Integer valueCol = firstMatch(col, "value", "spare amount");
            Integer taxCol = col.get("tax amount after discount");
            // The export writes the already-combined "Total Invoice Amount"
            // (this entity has no separately-persisted tax column to re-derive
            // "value + tax" from on reimport) - preferred directly over
            // recomputing from value+tax when present, so a reimport doesn't
            // silently lose whatever tax was folded into the original total.
            // Real source files (which have separate Value/Tax columns
            // instead) never have this column, so they're unaffected.
            Integer totalInvoiceAmountDirectCol = firstMatch(col, "total invoice amount", "total invoiced amount");
            // Real source files never have this column (see the old
            // hardcoded-0.0 comment below, now removed) - only this app's own
            // export does, so a reimport can recover it instead of always
            // discarding it back to 0.
            Integer labourAmountCol = col.get("labour amount");
            Integer dateCol = firstMatch(col, "date", "invoice date");

            // Added for Report Builder pivot field coverage (see
            // SpareConsumption entity's own comment) - real columns on the
            // source export that were never read at all before.
            Integer divisionCol = col.get("division");
            Integer invoiceStatusCol = col.get("invoice status");
            Integer modeOfPaymentCol = col.get("mode of payment");
            Integer invoiceTypeCol = col.get("invoice type");
            Integer partTypeCol = col.get("part type");
            Integer tmPartIndicatorCol = col.get("tm part indicator");
            Integer productCategoryCol = col.get("product category");
            Integer categoryCol = col.get("category");
            Integer orderTypeCol = col.get("order type");
            Integer orderSubTypeCol = firstMatch(col, "order sub-type", "order subtype", "order sub type");
            Integer dealerCol = col.get("dealer");
            Integer rateCol = col.get("rate");
            Integer cgstCol = col.get("cgst");
            Integer igstCol = col.get("igst");
            Integer sgstCol = col.get("sgst");
            Integer utgstCol = col.get("utgst");

            while (rowIterator.hasNext()) {

                Row row = rowIterator.next();
                rowNumber++;

                SpareConsumption spare = new SpareConsumption();

                String orderNumber = orderNumberCol != null ? getCellValue(row.getCell(orderNumberCol)) : null;
                String invoiceNumber = invoiceCol != null ? getCellValue(row.getCell(invoiceCol)) : null;
                String partNumber = partNumberCol != null ? getCellValue(row.getCell(partNumberCol)) : null;

                if ((invoiceNumber == null || invoiceNumber.isBlank()) && (orderNumber == null || orderNumber.isBlank())) {
                    skippedRows.add("Row " + rowNumber + ": Missing Invoice Number and Order Number");
                    continue;
                }

                // This export has no dedicated "JC Number" column - Order Number is
                // the closest link back to a job card, so it's used for both.
                spare.setJcNumber(jcCol != null ? getCellValue(row.getCell(jcCol)) : orderNumber);
                spare.setOrderNumber(orderNumber);
                spare.setInvoiceNumber(invoiceNumber);
                spare.setPartNumber(partNumber);
                spare.setPartDescription(partDescCol != null ? getCellValue(row.getCell(partDescCol)) : null);
                spare.setBillingType(billingTypeCol != null ? getCellValue(row.getCell(billingTypeCol)) : null);
                spare.setSoldQty(soldQtyCol != null ? getNumericValue(row.getCell(soldQtyCol)) : 0.0);

                double value = valueCol != null ? getNumericValue(row.getCell(valueCol)) : 0.0;
                double tax = taxCol != null ? getNumericValue(row.getCell(taxCol)) : 0.0;
                double totalInvoiceAmount = totalInvoiceAmountDirectCol != null
                        ? getNumericValue(row.getCell(totalInvoiceAmountDirectCol))
                        : value + tax;

                // Real spare-part-line-item source files have no labour
                // figure at all (hence the 0.0 default) - but this app's own
                // export does carry a real Labour Amount column, which a
                // reimport can now recover instead of always discarding it.
                spare.setLabourAmount(labourAmountCol != null ? getNumericValue(row.getCell(labourAmountCol)) : 0.0);
                spare.setSpareAmount(value);
                spare.setTotalInvoiceAmount(totalInvoiceAmount);
                // Persisted as its own field now (previously only used
                // transiently above to fold into totalInvoiceAmount), so it's
                // available as its own Report Builder pivot field.
                spare.setTaxAmountAfterDiscount(tax);
                spare.setInvoiceDate(dateCol != null ? getCellValue(row.getCell(dateCol)) : null);

                spare.setDivision(divisionCol != null ? getCellValue(row.getCell(divisionCol)) : null);
                spare.setInvoiceStatus(invoiceStatusCol != null ? getCellValue(row.getCell(invoiceStatusCol)) : null);
                spare.setModeOfPayment(modeOfPaymentCol != null ? getCellValue(row.getCell(modeOfPaymentCol)) : null);
                spare.setInvoiceType(invoiceTypeCol != null ? getCellValue(row.getCell(invoiceTypeCol)) : null);
                spare.setPartType(partTypeCol != null ? getCellValue(row.getCell(partTypeCol)) : null);
                spare.setTmPartIndicator(tmPartIndicatorCol != null ? getCellValue(row.getCell(tmPartIndicatorCol)) : null);
                spare.setProductCategory(productCategoryCol != null ? getCellValue(row.getCell(productCategoryCol)) : null);
                spare.setCategory(categoryCol != null ? getCellValue(row.getCell(categoryCol)) : null);
                spare.setOrderType(orderTypeCol != null ? getCellValue(row.getCell(orderTypeCol)) : null);
                spare.setOrderSubType(orderSubTypeCol != null ? getCellValue(row.getCell(orderSubTypeCol)) : null);
                spare.setDealer(dealerCol != null ? getCellValue(row.getCell(dealerCol)) : null);
                spare.setRate(rateCol != null ? getNumericValue(row.getCell(rateCol)) : 0.0);
                spare.setCgst(cgstCol != null ? getNumericValue(row.getCell(cgstCol)) : 0.0);
                spare.setIgst(igstCol != null ? getNumericValue(row.getCell(igstCol)) : 0.0);
                spare.setSgst(sgstCol != null ? getNumericValue(row.getCell(sgstCol)) : 0.0);
                spare.setUtgst(utgstCol != null ? getNumericValue(row.getCell(utgstCol)) : 0.0);
                // This export has no JC Number column, so branch is derived from
                // whichever of JC Number / Order Number is populated - falling
                // back to the invoice number's own branch encoding (see
                // TsvUtils.deriveBranchFromSpareInvoiceNumber) when neither
                // yields anything, which is the common case for real rows
                // whose JC/Order Number is blank or the literal placeholder
                // "Unspecified". See audit_findings.md Critical #11.
                String branch = deriveBranch(spare.getJcNumber() != null ? spare.getJcNumber() : orderNumber);
                if (branch == null) {
                    branch = TsvUtils.deriveBranchFromSpareInvoiceNumber(invoiceNumber);
                }
                spare.setBranch(branch);

                // A blank Part No collapses every such line for the same
                // invoice onto one identical key (see naturalKey()) - before
                // this fix, a plain Map.put() there meant the 2nd/3rd/... row
                // for the same invoice+blank-Part-No silently overwrote (and
                // so discarded) whatever the previous one had ALREADY put in
                // parsedByKey, losing real distinct line items even on a
                // single upload, not just across re-uploads (one real
                // invoice has been observed with 301 distinct dollar amounts
                // all sharing "" as Part No - see logSpareFieldChanges()'s
                // own comment). Suffixing every occurrence PAST the first
                // with a per-file counter keeps each one as its own
                // parsedByKey entry instead. The unsuffixed first occurrence
                // keeps the plain key so it still matches whatever single
                // existing row that key resolves to below (today's common
                // case - most invoices only ever have one blank-Part-No
                // line); occurrences 2+ get a key existingByKey can never
                // contain (it's only ever built from real, unsuffixed
                // natural keys), so they always insert as new rows rather
                // than being silently dropped or misattributed onto an
                // unrelated existing line. There's no reliable way to match
                // THOSE across separate uploads (no stable identity exists
                // for them at all - matching by file row order would repeat
                // the exact positional-read mistake flagged in
                // audit_findings.md for Invoice Cancellation), so they will
                // keep accumulating one row per upload; that's an accepted,
                // clearly-attributable trade-off, not a silent one - far
                // better than data loss or corrupting an unrelated line's
                // history.
                String baseKey = naturalKey(invoiceNumber, orderNumber, partNumber);
                String key = baseKey;
                if (partNumber == null || partNumber.isBlank()) {
                    int occurrence = blankPartOccurrence.merge(baseKey, 1, Integer::sum);
                    if (occurrence > 1) key = baseKey + "#" + occurrence;
                }
                parsedByKey.put(key, spare);
            }
        }

        // Batch-fetch existing rows for every invoice/order number seen in this
        // file, then match precisely (invoice-or-order + part) in Java so a daily
        // re-upload updates existing lines instead of creating duplicates.
        List<String> invoiceNumbers = new ArrayList<>();
        List<String> orderNumbers = new ArrayList<>();
        for (SpareConsumption s : parsedByKey.values()) {
            if (s.getInvoiceNumber() != null) invoiceNumbers.add(s.getInvoiceNumber());
            if (s.getOrderNumber() != null) orderNumbers.add(s.getOrderNumber());
        }
        // Batched in chunks of 5,000 per list (two separate single-column IN
        // queries) to stay well under Postgres/JDBC's ~65,535 bind-parameter
        // limit on a single query - a large file can easily have 40,000+ rows.
        //
        // Deterministic tie-break (lowest id wins) when more than one
        // physical row shares the same natural key - roughly half of all
        // rows with a real Part No have an exact-duplicate sibling from a
        // past bad re-upload (see audit_findings.md), and a plain last-
        // write-wins put() picked whichever duplicate Postgres happened to
        // return last for a given IN (...) query - not guaranteed stable
        // across separate uploads/requests. That let two consecutive
        // uploads match a DIFFERENT duplicate of the same key, so "Old
        // Value" in the change log could show blank even when a real prior
        // value existed on whichever duplicate got matched last time (see
        // SpareConsumptionHistoryController). merge() makes the choice
        // independent of query return order, so the SAME physical row is
        // always the one compared against/updated for a given key,
        // regardless of how Postgres orders the result set.
        Map<String, SpareConsumption> existingByKey = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(invoiceNumbers, 5000)) {
            for (SpareConsumption e : spareConsumptionRepository.findByInvoiceNumberIn(batch)) {
                existingByKey.merge(naturalKey(e.getInvoiceNumber(), e.getOrderNumber(), e.getPartNumber()), e,
                        (a, b) -> a.getId() <= b.getId() ? a : b);
            }
        }
        for (List<String> batch : TsvUtils.chunk(orderNumbers, 5000)) {
            for (SpareConsumption e : spareConsumptionRepository.findByOrderNumberIn(batch)) {
                String key = naturalKey(e.getInvoiceNumber(), e.getOrderNumber(), e.getPartNumber());
                if (existingByKey.containsKey(key)) continue; // an Invoice Number match already takes priority
                existingByKey.merge(key, e, (a, b) -> a.getId() <= b.getId() ? a : b);
            }
        }

        List<SpareConsumption> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        // One id per call, and one shared "observed at" timestamp for every
        // row this same upload touches - same pattern as WarrantyExcelService
        // (this app only ever sees periodic snapshot exports, not a live
        // feed, so "when did this change" really means "which upload first
        // showed it").
        String uploadBatchId = UUID.randomUUID().toString();
        LocalDateTime importedAt = LocalDateTime.now();
        List<SpareConsumptionChangeLog> changeLogEntries = new ArrayList<>();

        for (Map.Entry<String, SpareConsumption> entry : parsedByKey.entrySet()) {

            SpareConsumption parsed = entry.getValue();
            SpareConsumption existingRow = existingByKey.get(entry.getKey());

            if (existingRow == null) {
                toSave.add(parsed);
                newCount++;
                // Baseline entries for a brand-new line item - oldValue is
                // null (nothing to compare against yet), so these mark the
                // starting point later history/discrepancy queries walk
                // forward from. Skipped entirely for a blank Part No - see
                // logSpareFieldChanges()'s own comment for why.
                logSpareFieldChanges(changeLogEntries, null, parsed, importedAt, uploadBatchId);
                continue;
            }

            boolean changed = !safeEquals(existingRow.getJcNumber(), parsed.getJcNumber())
                    || !safeEquals(existingRow.getPartDescription(), parsed.getPartDescription())
                    || !safeEquals(existingRow.getBillingType(), parsed.getBillingType())
                    || !safeEquals(existingRow.getSoldQty(), parsed.getSoldQty())
                    || !safeEquals(existingRow.getSpareAmount(), parsed.getSpareAmount())
                    || !safeEquals(existingRow.getTotalInvoiceAmount(), parsed.getTotalInvoiceAmount())
                    || !safeEquals(existingRow.getInvoiceDate(), parsed.getInvoiceDate())
                    || !safeEquals(existingRow.getBranch(), parsed.getBranch())
                    // Added for the new Report Builder pivot fields - without
                    // these, a row whose only real changes are e.g. Division
                    // or CGST would be (wrongly) reported/skipped as
                    // unchanged, and re-importing would never backfill these
                    // columns on rows that existed before this field set was
                    // added.
                    || !safeEquals(existingRow.getTaxAmountAfterDiscount(), parsed.getTaxAmountAfterDiscount())
                    || !safeEquals(existingRow.getDivision(), parsed.getDivision())
                    || !safeEquals(existingRow.getInvoiceStatus(), parsed.getInvoiceStatus())
                    || !safeEquals(existingRow.getModeOfPayment(), parsed.getModeOfPayment())
                    || !safeEquals(existingRow.getInvoiceType(), parsed.getInvoiceType())
                    || !safeEquals(existingRow.getPartType(), parsed.getPartType())
                    || !safeEquals(existingRow.getTmPartIndicator(), parsed.getTmPartIndicator())
                    || !safeEquals(existingRow.getProductCategory(), parsed.getProductCategory())
                    || !safeEquals(existingRow.getCategory(), parsed.getCategory())
                    || !safeEquals(existingRow.getOrderType(), parsed.getOrderType())
                    || !safeEquals(existingRow.getOrderSubType(), parsed.getOrderSubType())
                    || !safeEquals(existingRow.getDealer(), parsed.getDealer())
                    || !safeEquals(existingRow.getRate(), parsed.getRate())
                    || !safeEquals(existingRow.getCgst(), parsed.getCgst())
                    || !safeEquals(existingRow.getIgst(), parsed.getIgst())
                    || !safeEquals(existingRow.getSgst(), parsed.getSgst())
                    || !safeEquals(existingRow.getUtgst(), parsed.getUtgst());

            if (!changed) {
                unchangedCount++;
                continue;
            }

            // Logged from the OLD getters before the mutations below
            // overwrite them - see logSpareFieldChanges() for exactly which
            // 9 fields are tracked (a narrower set than the `changed` check
            // above, which also covers non-tracked fields like Part
            // Description/Billing Type/Branch).
            logSpareFieldChanges(changeLogEntries, existingRow, parsed, importedAt, uploadBatchId);

            existingRow.setJcNumber(parsed.getJcNumber());
            existingRow.setPartDescription(parsed.getPartDescription());
            existingRow.setBillingType(parsed.getBillingType());
            existingRow.setSoldQty(parsed.getSoldQty());
            existingRow.setLabourAmount(parsed.getLabourAmount());
            existingRow.setSpareAmount(parsed.getSpareAmount());
            existingRow.setTotalInvoiceAmount(parsed.getTotalInvoiceAmount());
            existingRow.setInvoiceDate(parsed.getInvoiceDate());
            existingRow.setBranch(parsed.getBranch());
            existingRow.setTaxAmountAfterDiscount(parsed.getTaxAmountAfterDiscount());
            existingRow.setDivision(parsed.getDivision());
            existingRow.setInvoiceStatus(parsed.getInvoiceStatus());
            existingRow.setModeOfPayment(parsed.getModeOfPayment());
            existingRow.setInvoiceType(parsed.getInvoiceType());
            existingRow.setPartType(parsed.getPartType());
            existingRow.setTmPartIndicator(parsed.getTmPartIndicator());
            existingRow.setProductCategory(parsed.getProductCategory());
            existingRow.setCategory(parsed.getCategory());
            existingRow.setOrderType(parsed.getOrderType());
            existingRow.setOrderSubType(parsed.getOrderSubType());
            existingRow.setDealer(parsed.getDealer());
            existingRow.setRate(parsed.getRate());
            existingRow.setCgst(parsed.getCgst());
            existingRow.setIgst(parsed.getIgst());
            existingRow.setSgst(parsed.getSgst());
            existingRow.setUtgst(parsed.getUtgst());

            toSave.add(existingRow);
            updatedCount++;
        }

        spareConsumptionRepository.saveAll(toSave);
        spareConsumptionChangeLogRepository.saveAll(changeLogEntries);

        // Snapshot Viewer - see WarrantyExcelService.importWarranty()'s own
        // comment (mirrors it exactly).
        UploadBatch batch = new UploadBatch();
        batch.setEntityType(ENTITY_TYPE);
        batch.setBatchUuid(uploadBatchId);
        batch.setUploadedAt(importedAt);
        batch.setOriginalFilename(file.getOriginalFilename());
        batch.setNewCount(newCount);
        batch.setUpdatedCount(updatedCount);
        batch.setUnchangedCount(unchangedCount);
        List<SpareConsumption> allCurrent = spareConsumptionRepository.findAll();
        batch.setRowCount(allCurrent.size());
        batch = uploadBatchRepository.save(batch);

        List<SpareConsumptionSnapshot> snapshotRows = new ArrayList<>(allCurrent.size());
        for (SpareConsumption c : allCurrent) {
            snapshotRows.add(SpareConsumptionSnapshot.fromLive(c, batch.getId()));
        }
        spareConsumptionSnapshotRepository.saveAll(snapshotRows);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedByKey.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", skippedRows.size());
        result.put("skippedRows", skippedRows);
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Spare Consumption lines.");
        result.put("uploadBatchId", batch.getId());

        return result;
    }

    /** Invoice Number (falling back to Order Number) + Part Number identify a unique Spare Consumption line across re-uploads. */
    private String naturalKey(String invoiceNumber, String orderNumber, String partNumber) {
        String head = (invoiceNumber != null && !invoiceNumber.isBlank()) ? invoiceNumber : orderNumber;
        return (head == null ? "" : head) + "|" + (partNumber == null ? "" : partNumber);
    }

    private boolean safeEquals(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    // Only 9 specific fields are tracked here (Invoice Status, Rate, Sold
    // Qty, Value, Tax Amount After Discount, CGST, IGST, SGST, UTGST) - a
    // narrower set than every field the `changed` check above compares,
    // matching exactly what this feature was asked to track (see
    // SpareConsumptionHistoryService for which of these are also checked for
    // suspicious transitions). existingRowOrNull is null for a brand-new
    // line (every field logs a null-oldValue baseline entry, same as
    // WarrantyExcelService does for a brand-new claim).
    //
    // Skipped entirely when Part No is blank: Invoice Number + Part No is
    // this line's identity (see naturalKey()), but ~1/3 of real
    // spare_consumption rows have a blank Part No, and thousands of those
    // collapse many genuinely different physical lines from the SAME
    // invoice onto one blank-Part-No key (one real invoice observed with
    // 301 distinct dollar amounts all sharing "" as their Part No - a stray
    // historical import batch, not a false positive in this check). Logging
    // changes under that key would compare unrelated line items against
    // each other and produce meaningless, or actively misleading, history/
    // discrepancies - worse than no history at all for those lines. Real
    // Invoice Number is always populated in production data today (never
    // blank), so no equivalent fallback-to-Order-Number branch is needed the
    // way WarrantyClaimChangeLog falls back to jcNumber - if that ever stops
    // being true, this also skips logging rather than logging under an
    // unreliable key.
    private void logSpareFieldChanges(List<SpareConsumptionChangeLog> entries, SpareConsumption existingRowOrNull,
                                       SpareConsumption parsed, LocalDateTime importedAt, String uploadBatchId) {
        if (parsed.getInvoiceNumber() == null || parsed.getInvoiceNumber().isBlank()
                || parsed.getPartNumber() == null || parsed.getPartNumber().isBlank()) {
            return;
        }

        logFieldChange(entries, parsed, "invoiceStatus",
                existingRowOrNull == null ? null : existingRowOrNull.getInvoiceStatus(), parsed.getInvoiceStatus(), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "rate",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getRate()), formatAmount(parsed.getRate()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "soldQty",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getSoldQty()), formatAmount(parsed.getSoldQty()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "value",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getSpareAmount()), formatAmount(parsed.getSpareAmount()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "taxAmountAfterDiscount",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getTaxAmountAfterDiscount()), formatAmount(parsed.getTaxAmountAfterDiscount()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "cgst",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getCgst()), formatAmount(parsed.getCgst()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "igst",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getIgst()), formatAmount(parsed.getIgst()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "sgst",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getSgst()), formatAmount(parsed.getSgst()), importedAt, uploadBatchId);
        logFieldChange(entries, parsed, "utgst",
                existingRowOrNull == null ? null : formatAmount(existingRowOrNull.getUtgst()), formatAmount(parsed.getUtgst()), importedAt, uploadBatchId);
    }

    // Only queues a row when the two values actually differ (including the
    // null-vs-null "brand new line, field was already blank" case, which
    // correctly produces no history row since there's no real transition) -
    // same as WarrantyExcelService.logFieldChange().
    private void logFieldChange(List<SpareConsumptionChangeLog> entries, SpareConsumption parsed, String fieldName,
                                 String oldValue, String newValue, LocalDateTime changedAt, String uploadBatchId) {
        if (safeEquals(oldValue, newValue)) return;
        SpareConsumptionChangeLog entry = new SpareConsumptionChangeLog();
        entry.setInvoiceNumber(parsed.getInvoiceNumber());
        entry.setOrderNumber(parsed.getOrderNumber());
        entry.setPartNumber(parsed.getPartNumber());
        entry.setJcNumber(parsed.getJcNumber());
        entry.setFieldName(fieldName);
        entry.setOldValue(oldValue);
        entry.setNewValue(newValue);
        entry.setChangedAt(changedAt);
        entry.setUploadBatchId(uploadBatchId);
        entry.setIsReviewed(false); // explicit on every new row - see WarrantyClaimChangeLog's own comment for why existing historical rows are left null instead of backfilled
        entries.add(entry);
    }

    private String formatAmount(Double value) {
        return value == null ? null : String.valueOf(value);
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    // JC/Order Number format: "<prefix>-<dealer code>-<branch code>-<year>-<seq>".
    // parts[1] is a constant dealer code shared by every branch - parts[2] is
    // the real branch code, translated to a friendly city name.
    private String deriveBranch(String value) {
        if (value == null) return null;
        String[] parts = value.split("-");
        return parts.length > 2 ? TsvUtils.resolveLocation(parts[2]) : null;
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;

        try {
            if (cell.getCellType() == CellType.STRING) {
                return cell.getStringCellValue().trim();
            }
            if (cell.getCellType() == CellType.NUMERIC) {
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                return String.valueOf(cell.getNumericCellValue());
            }
            if (cell.getCellType() == CellType.BOOLEAN) {
                return String.valueOf(cell.getBooleanCellValue());
            }
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    private double getNumericValue(Cell cell) {
        if (cell == null) return 0.0;

        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            String value = getCellValue(cell);
            return value == null || value.isBlank() ? 0.0 : Double.parseDouble(value);
        } catch (Exception e) {
            return 0.0;
        }
    }
}