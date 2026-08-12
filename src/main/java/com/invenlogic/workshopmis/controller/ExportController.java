package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.ExcelExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;

@RestController
@RequestMapping("/api/export")
public class ExportController {

    private final ExcelExportService excelExportService;

    public ExportController(ExcelExportService excelExportService) {
        this.excelExportService = excelExportService;
    }

    private ResponseEntity<byte[]> buildResponse(ByteArrayOutputStream out, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(out.toByteArray());
    }

    @GetMapping("/jobcards")
    public ResponseEntity<byte[]> exportJobCards() throws Exception {
        return buildResponse(excelExportService.exportJobCards(), "jobcards_export.xlsx");
    }

    @GetMapping("/service-advisors")
    public ResponseEntity<byte[]> exportServiceAdvisors() throws Exception {
        return buildResponse(excelExportService.exportServiceAdvisors(), "service_advisors_export.xlsx");
    }

    @GetMapping("/warranty-claims")
    public ResponseEntity<byte[]> exportWarrantyClaims() throws Exception {
        return buildResponse(excelExportService.exportWarrantyClaims(), "warranty_claims_export.xlsx");
    }

    @GetMapping("/invoice-cancel")
    public ResponseEntity<byte[]> exportInvoiceCancel() throws Exception {
        return buildResponse(excelExportService.exportInvoiceCancel(), "invoice_cancel_export.xlsx");
    }
    @GetMapping("/test")
    public String test(){
        return "Export Controller OK";
    }


    @GetMapping("/spare-consumption")
    public ResponseEntity<byte[]> exportSpareConsumption() throws Exception {
        return buildResponse(excelExportService.exportSpareConsumption(), "spare_consumption_export.xlsx");
    }

    @GetMapping("/otc")
    public ResponseEntity<byte[]> exportOtc() throws Exception {
        return buildResponse(excelExportService.exportOtc(), "otc_export.xlsx");
    }

    @GetMapping("/offtake")
    public ResponseEntity<byte[]> exportOfftake() throws Exception {
        return buildResponse(excelExportService.exportOfftake(), "offtake_export.xlsx");
    }

    @GetMapping("/job-card-invoice")
    public ResponseEntity<byte[]> exportJobCardInvoice() throws Exception {
        return buildResponse(excelExportService.exportJobCardInvoice(), "job_card_invoice_export.xlsx");
    }
}