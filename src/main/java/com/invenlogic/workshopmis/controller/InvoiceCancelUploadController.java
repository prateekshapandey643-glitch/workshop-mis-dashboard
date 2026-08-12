package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.InvoiceCancelExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class InvoiceCancelUploadController {

    private final InvoiceCancelExcelService invoiceCancelExcelService;

    public InvoiceCancelUploadController(InvoiceCancelExcelService invoiceCancelExcelService) {
        this.invoiceCancelExcelService = invoiceCancelExcelService;
    }

    @PostMapping("/invoice-cancel")
    public Map<String, Object> uploadInvoiceCancel(
            @RequestParam("file") MultipartFile file) throws Exception {

        return invoiceCancelExcelService.importInvoiceCancel(file);
    }
}
