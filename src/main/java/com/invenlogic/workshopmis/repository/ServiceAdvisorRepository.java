package com.invenlogic.workshopmis.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.invenlogic.workshopmis.entity.ServiceAdvisor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ServiceAdvisorRepository extends JpaRepository<ServiceAdvisor, Long> {

    Optional<ServiceAdvisor> findByAdvisorId(String advisorId);

    List<ServiceAdvisor> findByAdvisorIdIn(Collection<String> advisorIds);

    // "branch" here is the raw dealer/branch code text field (e.g. "ShrBsr") -
    // left as a single free-text substring match, unlike "location" (the
    // friendly city name, e.g. "Indore") which now supports multi-select
    // (pre-lowercased by the controller before being passed in, same as
    // JobCardInvoiceRepository.search()'s own comment explains).
    @Query("SELECT a FROM ServiceAdvisor a WHERE " +
           "(:q IS NULL OR LOWER(a.advisorId) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%')) " +
           "  OR LOWER(a.advisorName) LIKE LOWER(CONCAT('%',CAST(:q AS string),'%'))) " +
           "AND (:branch IS NULL OR LOWER(a.branch) = LOWER(CAST(:branch AS string))) " +
           "AND (:locations IS NULL OR LOWER(a.location) IN :locations) " +
           "ORDER BY a.id DESC")
    List<ServiceAdvisor> search(@Param("q") String q, @Param("branch") String branch, @Param("locations") List<String> locations, Pageable pageable);

}