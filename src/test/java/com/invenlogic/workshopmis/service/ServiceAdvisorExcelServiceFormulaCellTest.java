package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.ServiceAdvisor;
import com.invenlogic.workshopmis.repository.ServiceAdvisorRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage: the real "Station" column (-> branch) in the Service
 * Advisor export is an Excel formula cell (e.g.
 * IF(E2="INDORE",E2,CONCATENATE("#",E2))) - getCellValue() used to fall
 * through to cell.toString() for any type it didn't explicitly recognize,
 * which for a formula cell returns the formula TEXT ITSELF rather than its
 * computed/displayed result. Every one of the table's 77 real rows ended up
 * with a distinct, useless "IF(E&lt;n&gt;=...)" string in branch instead of a
 * real value - this reproduces that exact formula and confirms the fix reads
 * the cell's cached (last-computed-by-Excel) result instead. No real
 * database is touched.
 */
class ServiceAdvisorExcelServiceFormulaCellTest {

    @SuppressWarnings("unchecked")
    @Test
    void readsTheCachedFormulaResultInsteadOfTheFormulaText() throws Exception {
        MockMultipartFile file;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("ServiceAdvisors");

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("User ID");
            header.createCell(1).setCellValue("Using Person");
            header.createCell(2).setCellValue("Station");
            header.createCell(3).setCellValue("Location");

            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("WA_2089314");
            data.createCell(1).setCellValue("Some Advisor");
            // A real formula cell, with its cached (last-computed-by-Excel)
            // result set explicitly - exactly how a real .xlsx stores a
            // formula: the formula text AND its last-known display value
            // side by side.
            data.createCell(2).setCellFormula("IF(E2=\"INDORE\",E2,CONCATENATE(\"#\",E2))");
            data.getCell(2).setCellValue("INDORE");
            data.createCell(3).setCellValue("INDORE");

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            file = new MockMultipartFile("file", "service_advisors.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        }

        ServiceAdvisorRepository repo = mock(ServiceAdvisorRepository.class);
        when(repo.findByAdvisorIdIn(any())).thenReturn(Collections.emptyList());

        ServiceAdvisorExcelService service = new ServiceAdvisorExcelService(repo);
        service.importServiceAdvisor(file);

        ArgumentCaptor<List<ServiceAdvisor>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        ServiceAdvisor saved = captor.getValue().get(0);

        assertEquals("INDORE", saved.getBranch(), "must read the formula's cached result, not the formula text");
        assertEquals("Indore", saved.getLocation());
    }
}
