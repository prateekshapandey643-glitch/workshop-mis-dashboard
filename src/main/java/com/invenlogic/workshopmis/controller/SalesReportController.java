package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.service.SalesReportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/sales-report")
public class SalesReportController {

    private final SalesReportService salesReportService;

    public SalesReportController(SalesReportService salesReportService) {
        this.salesReportService = salesReportService;
    }

    /**
     * Settings panel on the frontend toggles which sources feed the total,
     * then calls this again to recalculate. Defaults to all three sources on.
     */
    @GetMapping
    public Map<String, Object> report(
            @RequestParam(defaultValue = "true") boolean jobCardInvoice,
            @RequestParam(defaultValue = "true") boolean otc,
            @RequestParam(defaultValue = "true") boolean spareConsumption) {
        return salesReportService.buildReport(jobCardInvoice, otc, spareConsumption);
    }
}
