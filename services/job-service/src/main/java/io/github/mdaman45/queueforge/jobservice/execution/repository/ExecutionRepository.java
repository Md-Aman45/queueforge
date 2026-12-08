
package io.github.mdaman45.queueforge.jobservice.execution.repository;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.job.entity.Job;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ExecutionRepository extends JpaRepository<Execution, String> {

    List<Execution> findByJob(Job job);

    List<Execution> findByStatusAndNextAttemptAtLessThanEqual(
            ExecutionStatus status,
            Instant currentTime
    );

    /*
     * Atomically updates execution status only when
     * the current status matches the expected status.
     */
    @Modifying(
            flushAutomatically = true,
            clearAutomatically = true
    )
    @Query("""
            UPDATE Execution e
            SET e.status = :newStatus
            WHERE e.id = :executionId
            AND e.status = :currentStatus
            """)
    int updateStatusIfCurrent(
            @Param("executionId") String executionId,
            @Param("currentStatus") ExecutionStatus currentStatus,
            @Param("newStatus") ExecutionStatus newStatus
    );

    /*
     * Atomically claims a due retry execution.
     *
     * Returns:
     * 1 -> Retry successfully claimed.
     * 0 -> Retry already claimed or not due.
     */
    @Modifying(
            flushAutomatically = true,
            clearAutomatically = true
    )
    @Query("""
            UPDATE Execution e
            SET e.status = :newStatus,
                e.startedAt = :startedAt,
                e.nextAttemptAt = null
            WHERE e.id = :executionId
            AND e.status = :expectedStatus
            AND e.nextAttemptAt <= :currentTime
            """)
    int claimDueRetry(
            @Param("executionId") String executionId,
            @Param("expectedStatus") ExecutionStatus expectedStatus,
            @Param("newStatus") ExecutionStatus newStatus,
            @Param("startedAt") Instant startedAt,
            @Param("currentTime") Instant currentTime
    );
}
