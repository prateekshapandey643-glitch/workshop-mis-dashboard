package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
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
 * Regression coverage for audit_findings.md Critical #6: the Order Value /
 * Total Parts Amount / Parts Tax Amount columns used to be an exact-name-only
 * col.get(...) lookup that came back null for the real source file, silently
 * zeroing every one of 4,345 live rows with no indication anything was wrong.
 * Exercises the parser directly against a mocked repository - no real
 * database is touched, since there's no real sample source file on hand to
 * safely re-upload and confirm against.
 */
class OtcSaleImportServiceTest {

    @SuppressWarnings("unchecked")
    @Test
    void parsesCurrencyColumnsWhenHeaderMatchesAKnownCandidate() throws Exception {
        OtcSaleRepository repo = mock(OtcSaleRepository.class);
        when(repo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        String content =
                "Order #\tOrder Date\tStatus\tType\tSub Type\tAccount\tBilling Account\tChassis #\tSales Executive\tTeam\tActive\tClosed\tOrder Value\tTotal Parts Amount\tParts Tax Amount\n" +
                "OTC-ShrBsr-IP1-2627-000001\t01/01/2026\tClosed\tStandard\tRetail\tACC1\tBACC1\tCH123\tExec1\tTeamA\tY\tN\t1000.50\t900.25\t50.75\n";

        MockMultipartFile file = new MockMultipartFile(
                "file", "otc.csv", "text/csv", content.getBytes(StandardCharsets.UTF_16));

        OtcSaleImportService service = new OtcSaleImportService(repo);
        Map<String, Object> result = service.importOtc(file);

        assertEquals(1, result.get("newCount"));
        assertTrue(((List<String>) result.get("columnWarnings")).isEmpty());

        ArgumentCaptor<List<OtcSale>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        OtcSale saved = captor.getValue().get(0);

        assertEquals(1000.50, saved.getOrderValue());
        assertEquals(900.25, saved.getTotalPartsAmount());
        assertEquals(50.75, saved.getPartsTaxAmount());
    }

    @SuppressWarnings("unchecked")
    @Test
    void warnsInsteadOfSilentlyZeroingWhenCurrencyHeadersAreMissing() throws Exception {
        OtcSaleRepository repo = mock(OtcSaleRepository.class);
        when(repo.findByOrderNumberIn(any())).thenReturn(Collections.emptyList());

        // No Order Value / Total Parts Amount / Parts Tax Amount column at
        // all - reproduces the real production header row's apparent shape.
        String content =
                "Order #\tOrder Date\tStatus\n" +
                "OTC-ShrBsr-IP1-2627-000002\t01/01/2026\tOpen\n";

        MockMultipartFile file = new MockMultipartFile(
                "file", "otc.csv", "text/csv", content.getBytes(StandardCharsets.UTF_16));

        OtcSaleImportService service = new OtcSaleImportService(repo);
        Map<String, Object> result = service.importOtc(file);

        List<String> warnings = (List<String>) result.get("columnWarnings");
        assertEquals(3, warnings.size());

        ArgumentCaptor<List<OtcSale>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        OtcSale saved = captor.getValue().get(0);

        assertEquals(0.0, saved.getOrderValue());
        assertEquals(0.0, saved.getTotalPartsAmount());
        assertEquals(0.0, saved.getPartsTaxAmount());
    }
}
