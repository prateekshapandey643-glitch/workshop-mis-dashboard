package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.OtcSaleImportService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class OtcUploadController {

    private final OtcSaleImportService otcSaleImportService;

    public OtcUploadController(OtcSaleImportService otcSaleImportService) {
        this.otcSaleImportService = otcSaleImportService;
    }

    @PostMapping("/otc")
    public Map<String, Object> uploadOtc(@RequestParam("file") MultipartFile file) throws Exception {
        return otcSaleImportService.importOtc(file);
    }
}
