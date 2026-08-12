package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.SpareConsumptionDiscrepancyDTO;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.SpareConsumptionChangeLog;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.repository.SpareConsumptionChangeLogRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionSnapshotRepository;
import com.invenlogic.workshopmis.repository.UploadBatchRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * End-to-end regression coverage for extending change-tracking/discrepancy
 * detection to Spare Consumption uploads (same feature as
 * WarrantyClaimChangeLog, for a line item identified by Invoice Number +
 * Part No instead of a claim number). Runs the REAL
 * SpareConsumptionExcelService.importSpare() twice, simulating two real
 * re-uploads of the same line item with a known Rate decrease and a known
 * Invoice Status regression, then feeds the resulting change-log rows into
 * the REAL SpareConsumptionHistoryService and confirms the discrepancies are
 * detected and correctly flagged/not-flagged. No real database is touched -
 * both repositories are mocked, same pattern as
 * SpareConsumptionExcelServiceBranchTest/SpareConsumptionExportImportRoundTripTest.
 */
class SpareConsumptionChangeTrackingTest {

    // See SpareConsumptionExportImportRoundTripTest's own copy of this
    // helper for why it's needed (bare Mockito mock vs. real Spring Data
    // JPA save() semantics).
    private static UploadBatchRepository mockUploadBatchRepository() {
        UploadBatchRepository repo = mock(UploadBatchRepository.class);
        when(repo.save(any())).thenAnswer(inv -> {
            UploadBatch batch = inv.getArgument(0);
            batch.setId(1L);
            return batch;
        });
        return repo;
    }

    private MockMultipartFile buildWorkbook(String invoiceNumber, String partNumber, String invoiceStatus,
                                             double rate, double soldQty, double value) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Spares");

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Invoice Number");
            header.createCell(1).setCellValue("Part No");
            header.createCell(2).setCellValue("Invoice Status");
            header.createCell(3).setCellValue("Rate");
            header.createCell(4).setCellValue("Sold Qty");
            header.createCell(5).setCellValue("Value");

            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue(invoiceNumber);
            data.createCell(1).setCellValue(partNumber);
            data.createCell(2).setCellValue(invoiceStatus);
            data.createCell(3).setCellValue(rate);
            data.createCell(4).setCellValue(soldQty);
            data.createCell(5).setCellValue(value);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return new MockMultipartFile("file", "spares.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void rateDecreaseAndStatusRegressionAcrossTwoUploadsAreDetectedAndCorrectlyFlagged() throws Exception {
        String invoiceNumber = "ZZTEST-CHANGELOG-INV-0001";
        String partNumber = "ZZTEST-CHANGELOG-PART-0001";

        SpareConsumptionRepository spareRepo = mock(SpareConsumptionRepository.class);
        SpareConsumptionChangeLogRepository changeLogRepo = mock(SpareConsumptionChangeLogRepository.class);
        SpareConsumptionExcelService importService = new SpareConsumptionExcelService(spareRepo, changeLogRepo,
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));

        // ---- Upload 1: baseline - Approved, Rate 500, Sold Qty 10, Value 1000 ----
        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());
        importService.importSpare(buildWorkbook(invoiceNumber, partNumber, "Approved", 500.0, 10.0, 1000.0));

        ArgumentCaptor<List<SpareConsumption>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(spareRepo).saveAll(savedCaptor.capture());
        SpareConsumption savedRow = savedCaptor.getValue().get(0);
        assertEquals(invoiceNumber, savedRow.getInvoiceNumber());
        assertEquals(partNumber, savedRow.getPartNumber());

        ArgumentCaptor<List<SpareConsumptionChangeLog>> logCaptor = ArgumentCaptor.forClass(List.class);
        verify(changeLogRepo).saveAll(logCaptor.capture());
        List<SpareConsumptionChangeLog> firstBatchLogs = logCaptor.getValue();
        assertTrue(firstBatchLogs.stream().anyMatch(e -> "invoiceStatus".equals(e.getFieldName()) && e.getOldValue() == null && "Approved".equals(e.getNewValue())),
                "Baseline entry for invoiceStatus must be logged with a null oldValue");
        assertTrue(firstBatchLogs.stream().anyMatch(e -> "rate".equals(e.getFieldName()) && e.getOldValue() == null),
                "Baseline entry for rate must be logged with a null oldValue");

        // ---- Upload 2 (re-upload of the SAME line item): Rate 500->300 (decrease -
        // should flag), Invoice Status Approved->Created (regression - should
        // flag), Sold Qty 10->15 (increase - tracked but NOT suspicious),
        // Value 1000->1000 (unchanged - must NOT even be logged) ----
        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(List.of(savedRow));
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());
        Map<String, Object> secondResult = importService.importSpare(buildWorkbook(invoiceNumber, partNumber, "Created", 300.0, 15.0, 1000.0));
        assertEquals(0, secondResult.get("newCount"), "must match and update the existing line, not insert a duplicate");
        assertEquals(1, secondResult.get("updatedCount"));

        ArgumentCaptor<List<SpareConsumptionChangeLog>> logCaptor2 = ArgumentCaptor.forClass(List.class);
        verify(changeLogRepo, times(2)).saveAll(logCaptor2.capture());
        List<SpareConsumptionChangeLog> secondBatchLogs = logCaptor2.getAllValues().get(1);

        assertTrue(secondBatchLogs.stream().noneMatch(e -> "value".equals(e.getFieldName())),
                "Value did not actually change (1000 -> 1000) - must not produce a log entry at all");
        assertTrue(secondBatchLogs.stream().anyMatch(e -> "rate".equals(e.getFieldName()) && "500.0".equals(e.getOldValue()) && "300.0".equals(e.getNewValue())),
                "Rate decrease (500 -> 300) must be logged");
        assertTrue(secondBatchLogs.stream().anyMatch(e -> "invoiceStatus".equals(e.getFieldName()) && "Approved".equals(e.getOldValue()) && "Created".equals(e.getNewValue())),
                "Invoice Status regression (Approved -> Created) must be logged");
        assertTrue(secondBatchLogs.stream().anyMatch(e -> "soldQty".equals(e.getFieldName()) && "10.0".equals(e.getOldValue()) && "15.0".equals(e.getNewValue())),
                "Sold Qty increase (10 -> 15) is still tracked in the change log, just not flagged as suspicious");

        // ---- Feed everything logged across both uploads into the REAL
        // discrepancy-detection service and confirm exactly the 2 suspicious
        // transitions are flagged - not the Sold Qty increase, not either
        // baseline entry. ----
        List<SpareConsumptionChangeLog> allLogs = new ArrayList<>();
        allLogs.addAll(firstBatchLogs);
        allLogs.addAll(secondBatchLogs);

        SpareConsumptionChangeLogRepository historyRepo = mock(SpareConsumptionChangeLogRepository.class);
        when(historyRepo.findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc()).thenReturn(allLogs);
        SpareConsumptionHistoryService historyService = new SpareConsumptionHistoryService(
                historyRepo, mock(UploadBatchRepository.class), mock(SpareConsumptionSnapshotRepository.class));

        List<SpareConsumptionDiscrepancyDTO> flagged = historyService.findFlaggedDiscrepancies();
        assertEquals(2, flagged.size(), "Exactly the Rate decrease and Invoice Status regression must be flagged - nothing else");
        assertTrue(flagged.stream().anyMatch(d -> "rate".equals(d.getFieldName()) && d.getReason().contains("decreased")));
        assertTrue(flagged.stream().anyMatch(d -> "invoiceStatus".equals(d.getFieldName()) && d.getReason().contains("backward")));
        assertTrue(flagged.stream().allMatch(d -> invoiceNumber.equals(d.getInvoiceNumber()) && partNumber.equals(d.getPartNumber())));
    }

    @SuppressWarnings("unchecked")
    @Test
    void soldQtyAndRateIncreasesAreTrackedButNeverFlagged() throws Exception {
        String invoiceNumber = "ZZTEST-CHANGELOG-INV-0002";
        String partNumber = "ZZTEST-CHANGELOG-PART-0002";

        SpareConsumptionRepository spareRepo = mock(SpareConsumptionRepository.class);
        SpareConsumptionChangeLogRepository changeLogRepo = mock(SpareConsumptionChangeLogRepository.class);
        SpareConsumptionExcelService importService = new SpareConsumptionExcelService(spareRepo, changeLogRepo,
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));

        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());
        importService.importSpare(buildWorkbook(invoiceNumber, partNumber, "Created", 100.0, 5.0, 500.0));

        ArgumentCaptor<List<SpareConsumption>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(spareRepo).saveAll(savedCaptor.capture());
        SpareConsumption savedRow = savedCaptor.getValue().get(0);

        // Forward status move (Created -> Approved) and increases everywhere -
        // none of this should ever be flagged as suspicious.
        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(List.of(savedRow));
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());
        importService.importSpare(buildWorkbook(invoiceNumber, partNumber, "Approved", 200.0, 8.0, 800.0));

        ArgumentCaptor<List<SpareConsumptionChangeLog>> logCaptor = ArgumentCaptor.forClass(List.class);
        verify(changeLogRepo, times(2)).saveAll(logCaptor.capture());
        List<SpareConsumptionChangeLog> allLogs = new ArrayList<>();
        logCaptor.getAllValues().forEach(allLogs::addAll);

        SpareConsumptionChangeLogRepository historyRepo = mock(SpareConsumptionChangeLogRepository.class);
        when(historyRepo.findAllByOrderByInvoiceNumberAscPartNumberAscChangedAtAsc()).thenReturn(allLogs);
        SpareConsumptionHistoryService historyService = new SpareConsumptionHistoryService(
                historyRepo, mock(UploadBatchRepository.class), mock(SpareConsumptionSnapshotRepository.class));

        List<SpareConsumptionDiscrepancyDTO> flagged = historyService.findFlaggedDiscrepancies();
        assertTrue(flagged.isEmpty(), "Forward status move and value increases must never be flagged: " + flagged);
    }

    @SuppressWarnings("unchecked")
    @Test
    void blankPartNumberLineIsNeverLoggedToChangeHistoryAtAll() throws Exception {
        // Documented data-quality guard (see SpareConsumptionExcelService.
        // logSpareFieldChanges()) - real production data has thousands of
        // rows sharing a blank Part No under the same Invoice Number, so
        // Invoice Number + Part No isn't a reliable identity for them; this
        // confirms they're skipped rather than logged under a collision-prone key.
        SpareConsumptionRepository spareRepo = mock(SpareConsumptionRepository.class);
        SpareConsumptionChangeLogRepository changeLogRepo = mock(SpareConsumptionChangeLogRepository.class);
        SpareConsumptionExcelService importService = new SpareConsumptionExcelService(spareRepo, changeLogRepo,
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));

        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());
        importService.importSpare(buildWorkbook("ZZTEST-CHANGELOG-INV-0003", "", "Approved", 500.0, 10.0, 1000.0));

        ArgumentCaptor<List<SpareConsumptionChangeLog>> logCaptor = ArgumentCaptor.forClass(List.class);
        verify(changeLogRepo).saveAll(logCaptor.capture());
        assertTrue(logCaptor.getValue().isEmpty(), "A blank Part No line must produce zero change-log entries");
    }
}
