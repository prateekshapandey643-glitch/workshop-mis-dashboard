package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.JobCardInvoice;
import com.invenlogic.workshopmis.entity.OtcSale;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.repository.JobCardInvoiceRepository;
import com.invenlogic.workshopmis.repository.OtcSaleRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Combines Job Card Invoice + OTC Sales + Spare Consumption into a single
 * "Sales" figure, grouped by month and by year. Which of the three sources
 * feed into the total is controllable per-request (the frontend's Settings
 * panel toggles these), so the numbers can be recalculated on demand.
 */
@Service
public class SalesReportService {

    private final JobCardInvoiceRepository jobCardInvoiceRepository;
    private final OtcSaleRepository otcSaleRepository;
    private final SpareConsumptionRepository spareConsumptionRepository;

    public SalesReportService(JobCardInvoiceRepository jobCardInvoiceRepository,
                               OtcSaleRepository otcSaleRepository,
                               SpareConsumptionRepository spareConsumptionRepository) {
        this.jobCardInvoiceRepository = jobCardInvoiceRepository;
        this.otcSaleRepository = otcSaleRepository;
        this.spareConsumptionRepository = spareConsumptionRepository;
    }

    public Map<String, Object> buildReport(boolean includeJobCardInvoice, boolean includeOtc, boolean includeSpareConsumption) {

        // Keyed by "yyyy-MM" for monthly, "yyyy" for yearly.
        Map<String, Double> monthly = new TreeMap<>();
        Map<String, Double> yearly = new TreeMap<>();
        int unparseableDates = 0;

        if (includeJobCardInvoice) {
            for (JobCardInvoice i : jobCardInvoiceRepository.findAll()) {
                LocalDate date = i.getInvoiceDate();
                double amount = i.getTotalInvoicedAmount() != null ? i.getTotalInvoicedAmount() : 0;
                if (date == null) { unparseableDates++; continue; }
                add(monthly, yearly, date, amount);
            }
        }

        if (includeOtc) {
            for (OtcSale o : otcSaleRepository.findAll()) {
                LocalDate date = TsvUtils.parseFlexibleDate(o.getOrderDate());
                double amount = o.getOrderValue() != null ? o.getOrderValue() : 0;
                if (date == null) { unparseableDates++; continue; }
                add(monthly, yearly, date, amount);
            }
        }

        if (includeSpareConsumption) {
            for (SpareConsumption s : spareConsumptionRepository.findAll()) {
                LocalDate date = TsvUtils.parseFlexibleDate(s.getInvoiceDate());
                double amount = s.getTotalInvoiceAmount() != null ? s.getTotalInvoiceAmount() : 0;
                if (date == null) { unparseableDates++; continue; }
                add(monthly, yearly, date, amount);
            }
        }

        List<Map<String, Object>> monthlyList = new ArrayList<>();
        for (Map.Entry<String, Double> e : monthly.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", e.getKey());
            row.put("label", monthLabel(e.getKey()));
            row.put("amount", e.getValue());
            monthlyList.add(row);
        }
        // Latest first, capped to the most recent 24 months so the table stays readable.
        Collections.reverse(monthlyList);
        if (monthlyList.size() > 24) monthlyList = monthlyList.subList(0, 24);

        List<Map<String, Object>> yearlyList = new ArrayList<>();
        for (Map.Entry<String, Double> e : yearly.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("year", e.getKey());
            row.put("amount", e.getValue());
            yearlyList.add(row);
        }
        Collections.reverse(yearlyList);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("monthly", monthlyList);
        result.put("yearly", yearlyList);
        result.put("skippedNoDate", unparseableDates);
        return result;
    }

    private void add(Map<String, Double> monthly, Map<String, Double> yearly, LocalDate date, double amount) {
        String monthKey = String.format("%04d-%02d", date.getYear(), date.getMonthValue());
        String yearKey = String.valueOf(date.getYear());
        monthly.merge(monthKey, amount, Double::sum);
        yearly.merge(yearKey, amount, Double::sum);
    }

    private String monthLabel(String monthKey) {
        String[] parts = monthKey.split("-");
        int year = Integer.parseInt(parts[0]);
        int month = Integer.parseInt(parts[1]);
        String name = java.time.Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        return name + " " + year;
    }
}
