package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.SpareConsumption;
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
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #11: confirms
 * SpareConsumptionExcelService now falls back to deriving branch from the
 * invoice number when JC Number/Order Number can't yield one (blank, or the
 * literal placeholder "Unspecified" real rows carry instead of a real key) -
 * no real database touched, mocked repository only.
 */
class SpareConsumptionExcelServiceBranchTest {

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

    private MockMultipartFile buildWorkbook(String jcNumber, String orderNumber, String invoiceNumber) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Spares");

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("JC Number");
            header.createCell(1).setCellValue("Order Number");
            header.createCell(2).setCellValue("Invoice Number");
            header.createCell(3).setCellValue("Part No");
            header.createCell(4).setCellValue("Value");

            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue(jcNumber);
            data.createCell(1).setCellValue(orderNumber);
            data.createCell(2).setCellValue(invoiceNumber);
            data.createCell(3).setCellValue("PN123");
            data.createCell(4).setCellValue(500.0);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return new MockMultipartFile("file", "spares.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        }
    }

    @SuppressWarnings("unchecked")
    private SpareConsumption importOneRow(String jcNumber, String orderNumber, String invoiceNumber) throws Exception {
        SpareConsumptionRepository repo = mock(SpareConsumptionRepository.class);
        when(repo.findByInvoiceNumberIn(any())).thenReturn(Collections.emptyList());
        when(repo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        SpareConsumptionExcelService service = new SpareConsumptionExcelService(repo, mock(SpareConsumptionChangeLogRepository.class),
                mockUploadBatchRepository(), mock(SpareConsumptionSnapshotRepository.class));
        service.importSpare(buildWorkbook(jcNumber, orderNumber, invoiceNumber));

        ArgumentCaptor<List<SpareConsumption>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        return captor.getValue().get(0);
    }

    @Test
    void derivesBranchFromJcNumberWhenParseable() throws Exception {
        SpareConsumption saved = importOneRow("JC-ShrBsr-IP1-2627-000001", "", "ISHRIN2627000001");
        assertEquals("Indore", saved.getBranch());
    }

    @Test
    void fallsBackToInvoiceNumberWhenJcAndOrderNumberAreBlank() throws Exception {
        SpareConsumption saved = importOneRow("", "", "ISHRHO2627000002");
        assertEquals("Bhopal", saved.getBranch());
    }

    @Test
    void fallsBackToInvoiceNumberWhenJcNumberIsTheLiteralUnspecifiedPlaceholder() throws Exception {
        // Reproduces the real production row shape - "Unspecified" is not
        // blank, but also isn't a parseable hyphenated key.
        SpareConsumption saved = importOneRow("Unspecified", "Unspecified", "ISHRAA2627000003");
        assertEquals("Ujjain", saved.getBranch());
    }

    @Test
    void staysNullWhenNeitherKeyNorInvoiceNumberIsDerivable() throws Exception {
        SpareConsumption saved = importOneRow("Unspecified", "Unspecified", "1-206794939321");
        assertEquals(null, saved.getBranch());
    }
}
