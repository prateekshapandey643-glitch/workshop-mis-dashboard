package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.JobCardExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class JobCardUploadController {

    private final JobCardExcelService jobCardExcelService;

    public JobCardUploadController(JobCardExcelService jobCardExcelService) {
        this.jobCardExcelService = jobCardExcelService;
    }

    @PostMapping("/jobcard")
    public Map<String, Object> uploadJobCard(@RequestParam("file") MultipartFile file) throws Exception {

        System.out.println("===== UPLOAD HIT =====");
        System.out.println("File = " + file.getOriginalFilename());

        return jobCardExcelService.importJobCards(file);
    }
}