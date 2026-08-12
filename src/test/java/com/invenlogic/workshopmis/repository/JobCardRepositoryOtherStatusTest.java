package com.invenlogic.workshopmis.repository;

import com.invenlogic.workshopmis.entity.JobCard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for audit_findings.md High #18: real data has a
 * "Completed" job card status beyond the 3 (Open/Closed/Cancelled) this
 * dashboard used to hardcode - it was counted in Job Card Summary's Total
 * tile but invisible from every status pill and drill-down tile.
 * findOtherStatusJobCards() backs the new "Other" tile/pill mechanism and
 * must reconcile exactly against Total minus the 3 named statuses. Read-only
 * against the real database - no data is mutated.
 */
@SpringBootTest
class JobCardRepositoryOtherStatusTest {

    @Autowired
    private JobCardRepository repo;

    @Test
    void otherStatusRowsReconcileExactlyAgainstTotal() {
        long total = repo.count();
        long open = repo.countByStatusIgnoreCase("Open");
        long closed = repo.countByStatusIgnoreCase("Closed");
        long cancelled = repo.countByStatusIgnoreCase("Cancelled");

        List<JobCard> other = repo.findOtherStatusJobCards();

        assertEquals(total - open - closed - cancelled, other.size(),
                "Other must reconcile exactly against Total minus the 3 named statuses");
        assertTrue(other.stream().noneMatch(jc ->
                jc.getStatus() != null && List.of("open", "closed", "cancelled").contains(jc.getStatus().toLowerCase())),
                "Other must never include a row that's actually Open/Closed/Cancelled");
    }
}
