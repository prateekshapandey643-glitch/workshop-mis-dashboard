package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.WarrantyExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class WarrantyUploadController {

    private final WarrantyExcelService warrantyExcelService;

    public WarrantyUploadController(WarrantyExcelService warrantyExcelService) {
        this.warrantyExcelService = warrantyExcelService;
    }

    @PostMapping("/warranty")
    public Map<String, Object> uploadWarranty(@RequestParam("file") MultipartFile file) throws Exception {
        return warrantyExcelService.importWarranty(file);
    }
}
