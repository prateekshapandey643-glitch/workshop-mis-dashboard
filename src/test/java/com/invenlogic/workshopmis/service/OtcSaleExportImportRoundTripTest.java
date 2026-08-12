package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #16: exports a real
 * OtcSale row via ExcelExportService.exportOtc() (a real .xlsx) and feeds it
 * straight back into OtcSaleImportService.importOtc() - previously the
 * importer unconditionally decoded every upload as UTF-16 tab-delimited
 * text, so a real .xlsx produced garbage and 0 rows imported. Confirms the
 * new format auto-detection recognizes the real .xlsx and every field
 * round-trips instead of every row being skipped. No real database is
 * touched - both sides use a mocked repository.
 *
 * A row the importer judges unchanged is never added to the save list at
 * all (see JobCardExportImportRoundTripTest/OfftakeExportImportRoundTripTest
 * for the same shape), so - unlike the Spare Consumption/Job Card Invoice
 * round-trip tests, whose natural key differs from every field they check -
 * correctness here is verified purely through unchangedCount: if even one
 * field had round-tripped differently, this row would have been classified
 * "updated" instead.
 */
class OtcSaleExportImportRoundTripTest {

    @Test
    void reimportingTheAppsOwnXlsxExportRecognizesEveryFieldAsUnchanged() throws Exception {
        OtcSale original = new OtcSale();
        original.setOrderNumber("OTC-ShrBsr-IP1-2627-001717");
        original.setOrderDate("15/07/2026");
        original.setStatus("Closed");
        original.setOrderType("OTC Sales");
        original.setSubType("DEF");
        original.setAccount("SOME ACCOUNT");
        original.setBillingAccount("SOME ACCOUNT");
        original.setChassisNo("MAT828107S2J15905");
        original.setSalesExecutive("Exec1");
        original.setTeam("CSK1_2089314");
        original.setActive("Y");
        original.setClosed("N");
        original.setBranch("Indore");
        original.setOrderValue(1250.5);
        original.setTotalPartsAmount(1100.0);
        original.setPartsTaxAmount(150.5);

        OtcSaleRepository repo = mock(OtcSaleRepository.class);
        when(repo.findAll()).thenReturn(List.of(original));

        ExcelExportService exportService = new ExcelExportService(
                mock(JobCardRepository.class), mock(ServiceAdvisorRepository.class),
                mock(WarrantyClaimRepository.class), mock(InvoiceCancelRepository.class),
                mock(SpareConsumptionRepository.class), repo,
                mock(OfftakeRepository.class), mock(JobCardInvoiceRepository.class));

        byte[] exported = exportService.exportOtc().toByteArray();
        MockMultipartFile reuploaded = new MockMultipartFile("file", "otc_export.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exported);

        when(repo.findByOrderNumberIn(any())).thenReturn(List.of(original));

        OtcSaleImportService importService = new OtcSaleImportService(repo);
        Map<String, Object> result = importService.importOtc(reuploaded);

        assertEquals(0, result.get("newCount"), "reimporting the app's own export must UPDATE the existing row, not insert a duplicate");
        assertEquals(0, result.get("skippedCount"), "the row must not be skipped - Order Number must resolve correctly");
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());
        assertEquals(1, result.get("unchangedCount"), "every field round-tripped exactly, so nothing should even register as changed");
        assertEquals(0, result.get("updatedCount"));
    }
}
