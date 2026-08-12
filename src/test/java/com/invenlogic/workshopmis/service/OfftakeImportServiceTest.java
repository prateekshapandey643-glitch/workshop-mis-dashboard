package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.Offtake;
import com.invenlogic.workshopmis.repository.OfftakeRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for audit_findings.md Critical #7: Total Invoice Amount
 * / Total Tax Amount had no header-name fallback at all (unlike every sibling
 * column in this same file), and Invoice Date / P.O Date already had a
 * fallback whose real-world match status was never actually confirmed - live
 * data shows all 4 are 100% blank/zero. Exercises the parser directly against
 * a mocked repository - no real database touched, since there's no real
 * sample source file on hand to safely re-upload and confirm against.
 */
class OfftakeImportServiceTest {

    @SuppressWarnings("unchecked")
    @Test
    void parsesAllFourColumnsWhenHeaderUsesTheSpacedForm() throws Exception {
        OfftakeRepository repo = mock(OfftakeRepository.class);
        when(repo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        String content =
                "Order #\tPart #\tPart Description\tTransaction Date\tMovement Type\tStatus\tOrder Type\tWare House Name\tDivision Name\tVendor Name\tVendor Invoice #\tTotal Invoice Amount\tTotal Tax Amount\tChallan Qty\tRecd Qty\tChallan Date\tLine Item\tInvoice Date\tP.O Date\n" +
                "CPPUR-ShrBsr-EP1-2627-000007\tPN123\tBrake Pad\t01/01/2026\tReceive\tOn Hand\tPurchase\tMain WH\tSpares\tVendorA\tVINV1\t5000.00\t250.00\t10\t10\t01/01/2026\tL1\t02/01/2026\t28/12/2025\n";

        MockMultipartFile file = new MockMultipartFile(
                "file", "offtake.csv", "text/csv", content.getBytes(StandardCharsets.UTF_16));

        OfftakeImportService service = new OfftakeImportService(repo);
        Map<String, Object> result = service.importOfftake(file);

        assertEquals(1, result.get("newCount"));
        assertEquals(0, ((List<String>) result.get("columnWarnings")).size());

        ArgumentCaptor<List<Offtake>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        Offtake saved = captor.getValue().get(0);

        assertEquals(5000.00, saved.getTotalInvoiceAmount());
        assertEquals(250.00, saved.getTotalTaxAmount());
        assertEquals("02/01/2026", saved.getInvoiceDate());
        assertEquals("28/12/2025", saved.getPoDate());
    }

    @SuppressWarnings("unchecked")
    @Test
    void warnsInsteadOfSilentlyZeroingWhenTheseFourHeadersAreMissing() throws Exception {
        OfftakeRepository repo = mock(OfftakeRepository.class);
        when(repo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        // No Total Invoice Amount / Total Tax Amount / Invoice Date / P.O Date
        // column at all - reproduces the real production header row's
        // apparent shape (per audit_findings.md, all 4 are 100% blank/zero).
        String content =
                "Order #\tPart #\tStatus\n" +
                "CPPUR-ShrBsr-EP1-2627-000008\tPN456\tOn Hand\n";

        MockMultipartFile file = new MockMultipartFile(
                "file", "offtake.csv", "text/csv", content.getBytes(StandardCharsets.UTF_16));

        OfftakeImportService service = new OfftakeImportService(repo);
        Map<String, Object> result = service.importOfftake(file);

        List<String> warnings = (List<String>) result.get("columnWarnings");
        assertEquals(4, warnings.size());

        ArgumentCaptor<List<Offtake>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        Offtake saved = captor.getValue().get(0);

        assertEquals(0.0, saved.getTotalInvoiceAmount());
        assertEquals(0.0, saved.getTotalTaxAmount());
        assertNull(saved.getInvoiceDate());
        assertNull(saved.getPoDate());
    }
}
