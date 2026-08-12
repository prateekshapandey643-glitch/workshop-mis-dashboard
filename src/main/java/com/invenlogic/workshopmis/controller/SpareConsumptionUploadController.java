package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.SpareConsumptionExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class SpareConsumptionUploadController {

    private final SpareConsumptionExcelService spareConsumptionExcelService;

    public SpareConsumptionUploadController(SpareConsumptionExcelService spareConsumptionExcelService) {
        this.spareConsumptionExcelService = spareConsumptionExcelService;
    }

    @PostMapping("/spare")
    public Map<String, Object> uploadSpareConsumption(@RequestParam("file") MultipartFile file) throws Exception {

        System.out.println("===== UPLOAD HIT (spare) =====");
        System.out.println("File = " + file.getOriginalFilename());

        return spareConsumptionExcelService.importSpare(file);
    }
}
