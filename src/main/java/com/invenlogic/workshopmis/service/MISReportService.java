package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.dto.MISReportDTO;
import com.invenlogic.workshopmis.exception.JcNumberNotFoundException;
import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.entity.SpareConsumption;
import com.invenlogic.workshopmis.entity.InvoiceCancel;

import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.repository.SpareConsumptionRepository;
import com.invenlogic.workshopmis.repository.InvoiceCancelRepository;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MISReportService {

    private final JobCardRepository jobCardRepository;
    private final SpareConsumptionRepository spareConsumptionRepository;
    private final InvoiceCancelRepository invoiceCancelRepository;

    public MISReportService(
            JobCardRepository jobCardRepository,
            SpareConsumptionRepository spareConsumptionRepository,
            InvoiceCancelRepository invoiceCancelRepository) {

        this.jobCardRepository = jobCardRepository;
        this.spareConsumptionRepository = spareConsumptionRepository;
        this.invoiceCancelRepository = invoiceCancelRepository;
    }

    public MISReportDTO getMISReport(String jcNumber) {

        MISReportDTO dto = new MISReportDTO();

        // Job Card Data
        JobCard jobCard = jobCardRepository.findByJcNumberIgnoreCase(jcNumber)
                .orElseThrow(() -> new com.invenlogic.workshopmis.exception.JcNumberNotFoundException(jcNumber));

        dto.setJcNumber(jobCard.getJcNumber());
        dto.setVehicleNumber(jobCard.getVehicleNumber());
        dto.setServiceType(jobCard.getServiceType());
        dto.setStatus(jobCard.getStatus());
        dto.setServiceAdvisor(jobCard.getServiceAdvisor());
        dto.setBranch(jobCard.getBranch());

        // Spare Data
        List<SpareConsumption> spareList =
                spareConsumptionRepository.findByJcNumberIgnoreCase(jcNumber);

        if (!spareList.isEmpty()) {
            SpareConsumption spare = spareList.get(0);
            dto.setLabourAmount(spare.getLabourAmount());
            dto.setSpareAmount(spare.getSpareAmount());
            dto.setInvoiceAmount(spare.getTotalInvoiceAmount());
        }

        // Invoice Cancel Data
        InvoiceCancel invoiceCancel =
                invoiceCancelRepository
                .findByJcNumberIgnoreCase(jcNumber)
                .orElse(null);

        if (invoiceCancel != null) {
            dto.setCancelReason(invoiceCancel.getCancelReason());
        }

        return dto;
    }
}