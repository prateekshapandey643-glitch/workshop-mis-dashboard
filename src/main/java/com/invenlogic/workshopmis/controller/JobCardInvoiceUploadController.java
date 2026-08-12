package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.JobCardInvoiceExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class JobCardInvoiceUploadController {

    private final JobCardInvoiceExcelService jobCardInvoiceExcelService;

    public JobCardInvoiceUploadController(JobCardInvoiceExcelService jobCardInvoiceExcelService) {
        this.jobCardInvoiceExcelService = jobCardInvoiceExcelService;
    }

    @PostMapping("/job-card-invoice")
    public Map<String, Object> uploadJobCardInvoice(@RequestParam("file") MultipartFile file) throws Exception {
        return jobCardInvoiceExcelService.importInvoices(file);
    }
}
