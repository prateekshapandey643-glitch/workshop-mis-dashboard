package com.invenlogic.workshopmis.controller;

import com.invenlogic.workshopmis.entity.ServiceAdvisor;
import com.invenlogic.workshopmis.repository.ServiceAdvisorRepository;
import com.invenlogic.workshopmis.util.DistinctValueUtil;
import com.invenlogic.workshopmis.util.TsvUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/service-advisor")
public class ServiceAdvisorController {

    private final ServiceAdvisorRepository serviceAdvisorRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> DISTINCT_VALUE_FIELDS =
            Set.of("branch", "location");

    public ServiceAdvisorController(ServiceAdvisorRepository serviceAdvisorRepository) {
        this.serviceAdvisorRepository = serviceAdvisorRepository;
    }

    // Backs the Report Builder's Custom AutoFilter "Pick a value" dropdown -
    // see JobCardInvoiceController.distinctValues() for the full rationale.
    @GetMapping("/distinct-values")
    public List<String> distinctValues(@RequestParam String field) {
        if (!DISTINCT_VALUE_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unsupported field for distinct values: " + field);
        }
        return DistinctValueUtil.distinctStrings(entityManager, ServiceAdvisor.class, field);
    }

    @GetMapping("/search")
    public List<ServiceAdvisor> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) List<String> locations,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {

        return serviceAdvisorRepository.search(blankToNull(q), blankToNull(branch), lowerAll(locations), PageRequest.of(page, size));
    }

    // See JobCardInvoiceController.lowerAll() for why this lowercases the
    // list itself rather than relying on LOWER() inside the query.
    private List<String> lowerAll(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        return values.stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    @PostMapping
    public ServiceAdvisor add(@RequestBody ServiceAdvisor advisor) {
        if (advisor.getAdvisorId() == null || advisor.getAdvisorId().isBlank()) {
            throw new IllegalArgumentException("Advisor ID is required.");
        }
        if (serviceAdvisorRepository.findByAdvisorId(advisor.getAdvisorId()).isPresent()) {
            throw new IllegalArgumentException("Advisor ID already exists: " + advisor.getAdvisorId());
        }
        // See ServiceAdvisorExcelService's own comment - keeps manually-added
        // advisors consistent with imported ones (both Title Case).
        advisor.setLocation(TsvUtils.toTitleCase(advisor.getLocation()));
        return serviceAdvisorRepository.save(advisor);
    }

    @PutMapping("/{id}")
    public ServiceAdvisor update(@PathVariable Long id, @RequestBody ServiceAdvisor advisor) {
        if (advisor.getAdvisorId() == null || advisor.getAdvisorId().isBlank()) {
            throw new IllegalArgumentException("Advisor ID is required.");
        }
        ServiceAdvisor existing = serviceAdvisorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Service Advisor not found: " + id));

        // If the Advisor ID is being changed, make sure it doesn't collide with a different record.
        serviceAdvisorRepository.findByAdvisorId(advisor.getAdvisorId()).ifPresent(other -> {
            if (!other.getId().equals(id)) {
                throw new IllegalArgumentException("Advisor ID already exists: " + advisor.getAdvisorId());
            }
        });

        existing.setAdvisorId(advisor.getAdvisorId());
        existing.setAdvisorName(advisor.getAdvisorName());
        existing.setBranch(advisor.getBranch());
        existing.setLocation(TsvUtils.toTitleCase(advisor.getLocation()));
        return serviceAdvisorRepository.save(existing);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        if (!serviceAdvisorRepository.existsById(id)) {
            throw new IllegalArgumentException("Service Advisor not found: " + id);
        }
        serviceAdvisorRepository.deleteById(id);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
