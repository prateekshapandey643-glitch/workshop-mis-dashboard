package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.UploadBatch;
import com.invenlogic.workshopmis.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #13: exports a real
 * SpareConsumption row via ExcelExportService.exportSpareConsumption(), feeds
 * the resulting file straight back into
 * SpareConsumptionExcelService.importSpare() (exactly the "export, then
 * re-upload" workflow the app itself offers), and confirms every field
 * round-trips losslessly instead of collapsing to a zeroed, part-less
 * duplicate. No real database is touched - both sides use mocked
 * repositories.
 */
class SpareConsumptionExportImportRoundTripTest {

    // Real Spring Data JPA save() always returns the persisted entity (with
    // its generated id) - unlike a bare Mockito mock, which defaults to null
    // for a non-collection return type. Stubbed here so
    // SpareConsumptionExcelService.importSpare()'s Snapshot Viewer write
    // (batch = uploadBatchRepository.save(batch); ...batch.getId()...)
    // doesn't NPE in these tests, which otherwise don't care about batch
    // records at all.
    private static UploadBatchRepository mockUploadBatchRepository() {
        UploadBatchRepository repo = mock(UploadBatchRepository.class);
        when(repo.save(any())).thenAnswer(inv -> {
            UploadBatch batch = inv.getArgument(0);
            batch.setId(1L);
            return batch;
        });
        return repo;
    }

    @SuppressWarnings("unchecked")
    @Test
    void reimportingTheAppsOwnExportRecoversEveryFieldAndUpdatesInPlace() throws Exception {
        SpareConsumption original = new SpareConsumption();
        original.setJcNumber("JC-ShrBsr-IP1-2627-000123");
        original.setOrderNumber("JC-ShrBsr-IP1-2627-000123");
        original.setInvoiceNumber("ISHRIN2627000123");
        original.setPartNumber("PN99887766");
        original.setPartDescription("Brake Pad Assembly");
        original.setBillingType("Paid");
        original.setSoldQty(3.0);
        original.setInvoiceDate("2026-07-15");
        original.setLabourAmount(150.0);
        original.setSpareAmount(2200.0);
        original.setTotalInvoiceAmount(2530.75); // includes tax not separately stored anywhere
        original.setBranch("Indore");

        SpareConsumptionRepository spareRepo = mock(SpareConsumptionRepository.class);
        when(spareRepo.findAll()).thenReturn(List.of(original));

        ExcelExportService exportService = new ExcelExportService(
                mock(JobCardRepository.class), mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                spareRepo, mock(OtcSaleRepository.class),
                mock(OfftakeRepository.class), mock(JobCardInvoiceRepository.class));

        byte[] exported = exportService.exportSpareConsumption().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "spare_consumption_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        // Reimporting matches the existing row by Invoice Number + Part
        // Number, so it must come back as the SAME existing row via
        // findByInvoiceNumberIn - the whole point of Critical #13 was that
        // this used to never match (Part Number was unrecoverable) and
        // landed as a spurious new row instead.
        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(List.of(original));
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        SpareConsumptionExcelService importService = new SpareConsumptionExcelService(spareRepo, mock(SpareConsumptionChangeLogRepository.class),
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));
        Map<String, Object> result = importService.importSpare(reuploaded);

        assertEquals(0, result.get("newCount"), "reimporting the app's own export must UPDATE the existing row, not insert a duplicate");
        assertEquals(1, result.get("unchangedCount"), "every field round-tripped exactly, so nothing should even register as changed");

        ArgumentCaptor<List<SpareConsumption>> captor = ArgumentCaptor.forClass(List.class);
        verify(spareRepo).saveAll(captor.capture());
    }

    @SuppressWarnings("unchecked")
    @Test
    void multipleLineItemsOnTheSameInvoiceAllSurviveReimport() throws Exception {
        SpareConsumption line1 = new SpareConsumption();
        line1.setInvoiceNumber("ISHRIN2627000999");
        line1.setPartNumber("PN-AAA");
        line1.setSpareAmount(100.0);
        line1.setTotalInvoiceAmount(110.0);

        SpareConsumption line2 = new SpareConsumption();
        line2.setInvoiceNumber("ISHRIN2627000999");
        line2.setPartNumber("PN-BBB");
        line2.setSpareAmount(200.0);
        line2.setTotalInvoiceAmount(220.0);

        SpareConsumptionRepository spareRepo = mock(SpareConsumptionRepository.class);
        when(spareRepo.findAll()).thenReturn(List.of(line1, line2));

        ExcelExportService exportService = new ExcelExportService(
                mock(JobCardRepository.class), mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                spareRepo, mock(OtcSaleRepository.class),
                mock(OfftakeRepository.class), mock(JobCardInvoiceRepository.class));

        byte[] exported = exportService.exportSpareConsumption().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "spare_consumption_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        when(spareRepo.findByInvoiceNumberIn(any())).thenReturn(List.of(line1, line2));
        when(spareRepo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        SpareConsumptionExcelService importService = new SpareConsumptionExcelService(spareRepo, mock(SpareConsumptionChangeLogRepository.class),
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));
        Map<String, Object> result = importService.importSpare(reuploaded);

        // Before this fix, both lines shared the same (Invoice Number + blank
        // Part Number) key and collapsed onto one entry while parsing -
        // silently discarding one of the two real line items from the same
        // file. Both must now survive as 2 distinct parsed rows.
        assertEquals(2, result.get("importedCount"));
        assertTrue((Integer) result.get("unchangedCount") == 2 || (Integer) result.get("updatedCount") + (Integer) result.get("unchangedCount") == 2);
    }
}
