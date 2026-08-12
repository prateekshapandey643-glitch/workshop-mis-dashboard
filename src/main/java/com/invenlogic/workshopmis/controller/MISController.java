package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.dto.MISReportDTO;
import com.invenlogic.workshopmis.service.MISReportService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/mis")
public class MISController {


    private final MISReportService misReportService;


    public MISController(MISReportService misReportService) {
        this.misReportService = misReportService;
    }


    @GetMapping("/{jcNumber}")
    public MISReportDTO getMISReport(
            @PathVariable String jcNumber) {

        return misReportService.getMISReport(jcNumber);
    }
}