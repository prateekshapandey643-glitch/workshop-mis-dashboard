package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #15: exports a real
 * JobCard row via ExcelExportService.exportJobCards(), feeds the resulting
 * file straight back into JobCardExcelService.importJobCards() (exactly the
 * "export, then re-upload" workflow the app itself offers), and confirms
 * every field round-trips instead of the row being silently skipped (JC
 * Number is the sole required key here, so the old "jc #" vs "JC Number"
 * mismatch meant 100% of rows were skipped, not just this one). No real
 * database is touched - both sides use a mocked repository.
 */
class JobCardExportImportRoundTripTest {

    @SuppressWarnings("unchecked")
    @Test
    void reimportingTheAppsOwnExportUpdatesInPlaceWithNoDrift() throws Exception {
        JobCard original = new JobCard();
        original.setJcNumber("JC-ShrBsr-IP1-2627-000789");
        original.setVehicleNumber("MP09XY7890");
        original.setServiceAdvisor("AM2_2089314");
        original.setBranch("Indore");
        original.setStatus("Closed");
        original.setServiceType("On Site Repair");
        original.setDelayReason("Parts Unavailable");
        original.setOpenDate(LocalDate.of(2026, 6, 1));
        original.setClosedDate(LocalDate.of(2026, 6, 5));
        // Whole number deliberately - JobCardExcelService.getCellValue()'s
        // NUMERIC branch has a pre-existing (long) cast that truncates any
        // fractional value read back from a real numeric Excel cell. That's
        // a separate, out-of-scope quirk unrelated to the header-mismatch
        // bug this test covers (audit_findings.md Critical #15), so this
        // fixture avoids tripping over it rather than silently fixing it here.
        original.setExtraCharge(120.0);
        original.setChassisNo("MAT987654321");
        original.setModel("Signa 2825.TK");
        original.setJobType("Paid");
        original.setTotalInvoicedAmount(9800.0);

        JobCardRepository repo = mock(JobCardRepository.class);
        when(repo.findAll()).thenReturn(List.of(original));

        ExcelExportService exportService = new ExcelExportService(
                repo, mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                mock(SpareConsumptionRepository.class), mock(OtcSaleRepository.class),
                mock(OfftakeRepository.class), mock(JobCardInvoiceRepository.class));

        byte[] exported = exportService.exportJobCards().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "job_cards_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        when(repo.findByJcNumberIn(any())).thenReturn(List.of(original));

        JobCardExcelService importService = new JobCardExcelService(repo);
        Map<String, Object> result = importService.importJobCards(reuploaded);

        assertEquals(0, result.get("newCount"), "reimporting the app's own export must UPDATE the existing row, not insert a duplicate");
        assertEquals(0, result.get("skippedCount"), "the row must not be skipped - JC Number must resolve correctly");
        assertEquals(1, result.get("unchangedCount"), "every field round-tripped exactly, so nothing should even register as changed");
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<JobCard>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
    }
}
