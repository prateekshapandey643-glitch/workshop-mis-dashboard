package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.OfftakeImportService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class OfftakeUploadController {

    private final OfftakeImportService offtakeImportService;

    public OfftakeUploadController(OfftakeImportService offtakeImportService) {
        this.offtakeImportService = offtakeImportService;
    }

    @PostMapping("/offtake")
    public Map<String, Object> uploadOfftake(@RequestParam("file") MultipartFile file) throws Exception {
        return offtakeImportService.importOfftake(file);
    }
}
