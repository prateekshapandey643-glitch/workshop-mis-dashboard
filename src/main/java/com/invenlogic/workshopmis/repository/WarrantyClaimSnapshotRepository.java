package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.WarrantyClaimSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WarrantyClaimSnapshotRepository extends JpaRepository<WarrantyClaimSnapshot, Long> {

    // Powers the Snapshot Viewer - the full table exactly as it looked right
    // after one specific upload.
    List<WarrantyClaimSnapshot> findByUploadBatchId(Long uploadBatchId);
}
