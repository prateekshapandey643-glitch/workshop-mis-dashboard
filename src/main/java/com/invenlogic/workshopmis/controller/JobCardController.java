package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.JobCard;
import com.invenlogic.workshopmis.repository.JobCardRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

// Read-only listing/search for JobCard rows - uploads themselves go through
// JobCardUploadController (/api/upload/jobcard). Added so Report Builder can
// offer "Job Card" as its own data source, same as Job Card Invoice/Spare
// Consumption/OTC/Offtake already could.
@RestController
@RequestMapping("/api/job-card")
public class JobCardController {

    private final JobCardRepository jobCardRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("status", "branch", "serviceType");

    public JobCardController(JobCardRepository jobCardRepository) {
        this.jobCardRepository = jobCardRepository;
    }

    @GetMapping("/search")
    public List<JobCard> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return jobCardRepository.search(blankToNull(q), blankToNull(branch), blankToNull(status), PageRequest.of(page, size));
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for the full rationale.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, JobCard.class, field);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
