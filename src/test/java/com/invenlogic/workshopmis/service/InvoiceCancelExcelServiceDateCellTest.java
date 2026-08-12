package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.InvoiceCancel;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Medium #33: Cancel Date used to
 * be read via a plain numeric getCellValue() branch with no Excel-date
 * awareness at all, storing the raw serial number (e.g. "46223.8007407407")
 * as literal text instead of a real date - the same class of bug already
 * fixed in SpareConsumptionExcelService/JobCardInvoiceExcelService/
 * JobCardExcelService. Reproduces a real Excel date-formatted cell (POI
 * marks a numeric cell as date-formatted via its CellStyle's data format,
 * exactly how a real .xlsx does it) and confirms the fix converts it to a
 * real ISO date string. No real database is touched.
 */
class InvoiceCancelExcelServiceDateCellTest {

    @SuppressWarnings("unchecked")
    @Test
    void readsARealCalendarDateInsteadOfARawExcelSerialNumber() throws Exception {
        MockMultipartFile file;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("InvoiceCancel");
            CreationHelper createHelper = wb.getCreationHelper();
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(createHelper.createDataFormat().getFormat("m/d/yy"));

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("JC Number");
            header.createCell(1).setCellValue("Invoice Number");
            header.createCell(2).setCellValue("Cancel Date");

            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("JC-ShrBsr-IP1-2627-000123");
            data.createCell(1).setCellValue("INV-000123");
            // A genuinely date-formatted numeric cell - exactly how a real
            // .xlsx stores a date (a plain number under the hood, tagged
            // date-formatted via the cell's style), not a string.
            var dateCell = data.createCell(2);
            dateCell.setCellValue(LocalDateTime.of(2026, 7, 15, 19, 13, 3));
            dateCell.setCellStyle(dateStyle);

            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            file = new MockMultipartFile("file", "invoice_cancel.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        }

        InvoiceCancelRepository repo = mock(InvoiceCancelRepository.class);
        when(repo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());

        InvoiceCancelExcelService service = new InvoiceCancelExcelService(repo);
        service.importInvoiceCancel(file);

        ArgumentCaptor<List<InvoiceCancel>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        InvoiceCancel saved = captor.getValue().get(0);

        assertEquals("2026-07-15", saved.getCancelDate(),
                "must read a real calendar date, not a raw Excel serial number like \"46223.80...\"");
    }
}
