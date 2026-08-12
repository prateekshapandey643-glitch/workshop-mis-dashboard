package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCardInvoice;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #8: Spare Amount was
 * looked up by the exact header "spares amount" (plural) - its sibling
 * column, Labour Amount, and the export's own header are both singular. That
 * mismatch is why spare_amount is 0 for every one of 26,383 real rows with no
 * error surfaced. No real database is touched here - the parser is exercised
 * directly against a mocked repository and an in-memory .xlsx workbook.
 */
class JobCardInvoiceExcelServiceTest {

    private MockMultipartFile buildWorkbook(String spareHeader) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Invoices");

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("JC #");
            header.createCell(1).setCellValue("Invoice Number");
            header.createCell(2).setCellValue("Vehicle Number");
            header.createCell(3).setCellValue("Total Invoiced Amount");
            header.createCell(4).setCellValue("Labour Amount");
            header.createCell(5).setCellValue(spareHeader);

            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("JC-ShrBsr-IP1-2627-000001");
            data.createCell(1).setCellValue("ISHRHO2627000001");
            data.createCell(2).setCellValue("MP09AB1234");
            data.createCell(3).setCellValue(4520.0);
            data.createCell(4).setCellValue(450.0);
            data.createCell(5).setCellValue(3466.0);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return new MockMultipartFile("file", "invoices.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void parsesSpareAmountWhenHeaderIsSingular() throws Exception {
        JobCardInvoiceRepository repo = mock(JobCardInvoiceRepository.class);
        when(repo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());

        JobCardInvoiceExcelService service = new JobCardInvoiceExcelService(repo);
        Map<String, Object> result = service.importInvoices(buildWorkbook("Spare Amount"));

        assertEquals(1, result.get("newCount"));
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<JobCardInvoice>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        assertEquals(3466.0, captor.getValue().get(0).getSpareAmount());
    }

    @SuppressWarnings("unchecked")
    @Test
    void stillParsesSpareAmountWhenHeaderIsThePluralFallback() throws Exception {
        JobCardInvoiceRepository repo = mock(JobCardInvoiceRepository.class);
        when(repo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());

        JobCardInvoiceExcelService service = new JobCardInvoiceExcelService(repo);
        Map<String, Object> result = service.importInvoices(buildWorkbook("Spares Amount"));

        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<JobCardInvoice>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        assertEquals(3466.0, captor.getValue().get(0).getSpareAmount());
    }

    @SuppressWarnings("unchecked")
    @Test
    void warnsInsteadOfSilentlyZeroingWhenNeitherSpellingIsPresent() throws Exception {
        JobCardInvoiceRepository repo = mock(JobCardInvoiceRepository.class);
        when(repo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());

        JobCardInvoiceExcelService service = new JobCardInvoiceExcelService(repo);
        Map<String, Object> result = service.importInvoices(buildWorkbook("Parts Value"));

        List<String> warnings = (List<String>) result.get("columnWarnings");
        assertEquals(1, warnings.size());

        ArgumentCaptor<List<JobCardInvoice>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        assertEquals(0.0, captor.getValue().get(0).getSpareAmount());
    }
}
