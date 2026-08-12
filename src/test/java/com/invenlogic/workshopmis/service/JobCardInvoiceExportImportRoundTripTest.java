package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCardInvoice;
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
 * Regression coverage for audit_findings.md Critical #14: exports a real
 * JobCardInvoice row via ExcelExportService.exportJobCardInvoice(), feeds the
 * resulting file straight back into
 * JobCardInvoiceExcelService.importInvoices() (exactly the "export, then
 * re-upload" workflow the app itself offers), and confirms every field
 * round-trips losslessly instead of being nulled/zeroed on the matched
 * existing row (the natural key here is Invoice Number, so a mismatch here
 * doesn't just skip a row - it actively corrupts one). No real database is
 * touched - both sides use a mocked repository.
 */
class JobCardInvoiceExportImportRoundTripTest {

    @SuppressWarnings("unchecked")
    @Test
    void reimportingTheAppsOwnExportUpdatesInPlaceWithNoDrift() throws Exception {
        JobCardInvoice original = new JobCardInvoice();
        original.setJcNumber("JC-ShrBsr-IP1-2627-000456");
        original.setInvoiceNumber("ISHRIN2627000456");
        original.setStatus("Closed");
        original.setServiceType("On Site Repair");
        original.setServiceAdvisorId("AM2_2089314");
        original.setVehicleNumber("MP09AB1234");
        original.setInvoiceType("Standard");
        original.setInvoiceStatus("New");
        original.setInvoiceDate(LocalDate.of(2026, 7, 15));
        original.setInvoiceCancelledDate(null);
        original.setOpenDate(LocalDate.of(2026, 7, 10));
        original.setClosedDate(LocalDate.of(2026, 7, 14));
        original.setChassisNo("MAT123456789");
        original.setBranch("Indore");
        original.setClaimType("Standard");
        original.setTotalInvoicedAmount(4520.0);
        original.setTotalTax(604.16);
        original.setTotalLabour(450.0);
        original.setPaidLabour(450.0);
        original.setInvoicedLabour(450.0);
        original.setSpareAmount(3465.84);
        original.setLabourAmount(450.0);

        JobCardInvoiceRepository repo = mock(JobCardInvoiceRepository.class);
        when(repo.findAll()).thenReturn(List.of(original));

        ExcelExportService exportService = new ExcelExportService(
                mock(JobCardRepository.class), mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                mock(SpareConsumptionRepository.class), mock(OtcSaleRepository.class),
                mock(OfftakeRepository.class), repo);

        byte[] exported = exportService.exportJobCardInvoice().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "job_card_invoice_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        when(repo.findByInvoiceNumberIn(any())).thenReturn(List.of(original));

        JobCardInvoiceExcelService importService = new JobCardInvoiceExcelService(repo);
        Map<String, Object> result = importService.importInvoices(reuploaded);

        assertEquals(0, result.get("newCount"), "reimporting the app's own export must UPDATE the existing row, not insert a duplicate");
        assertEquals(1, result.get("unchangedCount"), "every field round-tripped exactly, so nothing should even register as changed");
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<JobCardInvoice>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
    }
}
