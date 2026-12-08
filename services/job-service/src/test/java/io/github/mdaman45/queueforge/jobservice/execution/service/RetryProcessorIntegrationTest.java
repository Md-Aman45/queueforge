
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.execution.repository.ExecutionRepository;
import io.github.mdaman45.queueforge.jobservice.execution.scheduler.RetryScheduler;
import io.github.mdaman45.queueforge.jobservice.job.entity.Job;
import io.github.mdaman45.queueforge.jobservice.job.enums.JobStatus;
import io.github.mdaman45.queueforge.jobservice.job.enums.JobType;
import io.github.mdaman45.queueforge.jobservice.job.repository.JobRepository;
import io.github.mdaman45.queueforge.jobservice.retry.entity.RetryPolicy;
import io.github.mdaman45.queueforge.jobservice.retry.enums.BackoffStrategy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class RetryProcessorIntegrationTest {

    @Autowired
    private RetryProcessor retryProcessor;

    @Autowired
    private ExecutionRepository executionRepository;

    @Autowired
    private JobRepository jobRepository;

    @MockitoSpyBean
    private ExecutionDispatcher executionDispatcher;

    @MockitoBean
    private RetryScheduler retryScheduler;

    @Test
    void shouldDispatchOnlyDueRetryExecutions() {

        // Create separate retry policies for both jobs.
        RetryPolicy dueRetryPolicy =
                new RetryPolicy(
                        3,
                        true,
                        5,
                        BackoffStrategy.FIXED
                );

        RetryPolicy futureRetryPolicy =
                new RetryPolicy(
                        3,
                        true,
                        5,
                        BackoffStrategy.FIXED
                );

        // Create the job whose retry is due.
        Job dueJob =
                new Job(
                        "Due Retry Integration Test",
                        JobType.COMMUNICATION,
                        JobStatus.RETRYING,
                        dueRetryPolicy
                );

        // Create the job whose retry is not yet due.
        Job futureJob =
                new Job(
                        "Future Retry Integration Test",
                        JobType.COMMUNICATION,
                        JobStatus.RETRYING,
                        futureRetryPolicy
                );

        Job savedDueJob =
                jobRepository.save(dueJob);

        Job savedFutureJob =
                jobRepository.save(futureJob);

        // Create the due retry execution.
        Execution dueExecution =
                new Execution(
                        savedDueJob,
                        ExecutionStatus.WAITING_FOR_RETRY,
                        2
                );

        dueExecution.setNextAttemptAt(
                Instant.now().minusSeconds(10)
        );

        // Create the future retry execution.
        Execution futureExecution =
                new Execution(
                        savedFutureJob,
                        ExecutionStatus.WAITING_FOR_RETRY,
                        2
                );

        futureExecution.setNextAttemptAt(
                Instant.now().plusSeconds(3600)
        );

        Execution savedDueExecution =
                executionRepository.saveAndFlush(dueExecution);

        Execution savedFutureExecution =
                executionRepository.saveAndFlush(futureExecution);

        // Process eligible retries.
        retryProcessor.processDueRetries();

        // Reload executions from the database.
        Execution updatedDueExecution =
                executionRepository
                        .findById(savedDueExecution.getId())
                        .orElseThrow();

        Execution updatedFutureExecution =
                executionRepository
                        .findById(savedFutureExecution.getId())
                        .orElseThrow();

        // Verify that the due execution has started.
        assertEquals(
                ExecutionStatus.STARTED,
                updatedDueExecution.getStatus()
        );

        assertNull(
                updatedDueExecution.getNextAttemptAt()
        );

        // Verify that the future execution is unchanged.
        assertEquals(
                ExecutionStatus.WAITING_FOR_RETRY,
                updatedFutureExecution.getStatus()
        );

        assertNotNull(
                updatedFutureExecution.getNextAttemptAt()
        );

        // Verify that only the due execution was dispatched.
        verify(executionDispatcher, times(1))
                .dispatch(
                        argThat(execution ->
                                execution.getId().equals(
                                        savedDueExecution.getId()
                                )
                        )
                );
    }
}
