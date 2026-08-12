package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.UploadBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UploadBatchRepository extends JpaRepository<UploadBatch, Long> {

    // Powers the Snapshot Viewer's batch picker - most recent upload first.
    List<UploadBatch> findByEntityTypeOrderByUploadedAtDesc(String entityType);
}
