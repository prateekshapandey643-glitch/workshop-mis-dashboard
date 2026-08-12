package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.ServiceAdvisorExcelService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class ServiceAdvisorUploadController {

    private final ServiceAdvisorExcelService serviceAdvisorExcelService;

    public ServiceAdvisorUploadController(ServiceAdvisorExcelService serviceAdvisorExcelService) {
        this.serviceAdvisorExcelService = serviceAdvisorExcelService;
    }

    @PostMapping("/service-advisor")
    public Map<String, Object> uploadServiceAdvisor(@RequestParam("file") MultipartFile file) throws Exception {
        return serviceAdvisorExcelService.importServiceAdvisor(file);
    }
}
