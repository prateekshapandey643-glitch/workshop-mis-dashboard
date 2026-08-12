package com.invenlogic.workshopmis.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import com.invenlogic.workshopmis.entity.SpareInvoice;

public interface SpareInvoiceRepository extends JpaRepository<SpareInvoice, Long> {
    SpareInvoice findByJcNumberIgnoreCase(String jcNumber);
}