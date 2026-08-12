package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #17: exports a real
 * Offtake row via ExcelExportService.exportOfftake() (a real .xlsx) and
 * feeds it straight back into OfftakeImportService.importOfftake() -
 * previously the importer unconditionally decoded every upload as UTF-16
 * tab-delimited text (same bug class as OTC), plus 7 of 20 header names
 * didn't match the export's own wording. Confirms the new format
 * auto-detection recognizes the real .xlsx and every field round-trips
 * instead of every row being skipped. No real database is touched - both
 * sides use a mocked repository.
 */
class OfftakeExportImportRoundTripTest {

    @SuppressWarnings("unchecked")
    @Test
    void reimportingTheAppsOwnXlsxExportUpdatesInPlaceWithNoDrift() throws Exception {
        Offtake original = new Offtake();
        original.setOrderNumber("CPPUR-ShrBsr-IP1-2627-000007");
        original.setPartNumber("PN570114110299");
        original.setPartDescription("NOX SENSOR ASSY BS6-PH2");
        original.setTransactionDate("15/07/2026");
        original.setMovementType("Receive");
        original.setStatus("On Hand");
        original.setOrderType("Purchase Order");
        original.setWarehouseName("TMCV-PARTS-W-BHO-2089314-ShrBsr-Indore");
        original.setDivisionName("2089314-Sv&Pa-Indore-ShrBsr");
        original.setVendorName("TATA MOTORS");
        original.setVendorInvoiceNumber("ISBRLA2627003131");
        original.setBranch("Indore");
        original.setTotalInvoiceAmount(5000.0);
        original.setTotalTaxAmount(250.0);
        original.setChallanQuantity(1.0);
        original.setRecdQty(1.0);
        original.setChallanDate("14/07/2026");
        original.setLineItem("1");
        original.setInvoiceDate("15/07/2026");
        original.setPoDate("10/07/2026");

        OfftakeRepository repo = mock(OfftakeRepository.class);
        when(repo.findAll()).thenReturn(List.of(original));

        ExcelExportService exportService = new ExcelExportService(
                mock(JobCardRepository.class), mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                mock(SpareConsumptionRepository.class), mock(OtcSaleRepository.class),
                repo, mock(JobCardInvoiceRepository.class));

        byte[] exported = exportService.exportOfftake().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "offtake_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        when(repo.findByOrderNumberIn(any())).thenReturn(List.of(original));

        OfftakeImportService importService = new OfftakeImportService(repo);
        Map<String, Object> result = importService.importOfftake(reuploaded);

        assertEquals(0, result.get("newCount"), "reimporting the app's own export must UPDATE the existing row, not insert a duplicate");
        assertEquals(0, result.get("skippedCount"), "the row must not be skipped - Order Number/Part Number must resolve correctly");
        assertEquals(1, result.get("unchangedCount"), "every field round-tripped exactly, so nothing should even register as changed");
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<Offtake>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
    }
}
