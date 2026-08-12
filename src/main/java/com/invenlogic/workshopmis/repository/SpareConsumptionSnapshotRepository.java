package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.SpareConsumptionSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SpareConsumptionSnapshotRepository extends JpaRepository<SpareConsumptionSnapshot, Long> {

    // Powers the Snapshot Viewer - the full table exactly as it looked right
    // after one specific upload.
    List<SpareConsumptionSnapshot> findByUploadBatchId(Long uploadBatchId);
}
