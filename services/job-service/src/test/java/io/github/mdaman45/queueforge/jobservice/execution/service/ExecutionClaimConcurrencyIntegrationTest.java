
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.execution.repository.ExecutionRepository;
import io.github.mdaman45.queueforge.jobservice.job.entity.Job;
import io.github.mdaman45.queueforge.jobservice.job.enums.JobStatus;
import io.github.mdaman45.queueforge.jobservice.job.enums.JobType;
import io.github.mdaman45.queueforge.jobservice.job.repository.JobRepository;
import io.github.mdaman45.queueforge.jobservice.retry.entity.RetryPolicy;
import io.github.mdaman45.queueforge.jobservice.retry.enums.BackoffStrategy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @SpringBootTest
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class ExecutionClaimConcurrencyIntegrationTest {

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private ExecutionRepository executionRepository;

    @Autowired
    private JobRepository jobRepository;

    @Test
    void shouldAllowOnlyOneThreadToClaimExecution()
            throws Exception {

        RetryPolicy retryPolicy = new RetryPolicy(
                3,
                true,
                5,
                BackoffStrategy.FIXED
        );

        Job job = new Job(
                "Concurrent Claim Integration Test",
                JobType.COMMUNICATION,
                JobStatus.ACCEPTED,
                retryPolicy
        );

        Job savedJob = jobRepository.save(job);

        Execution execution = new Execution(
                savedJob,
                ExecutionStatus.STARTED,
                1
        );

        execution.setStartedAt(Instant.now());

        Execution savedExecution =
                executionRepository.saveAndFlush(execution);

        String executionId = savedExecution.getId();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {

            Future<Boolean> firstClaim = executor.submit(() -> {

                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timed out waiting to start first claim"
                    );
                }

                return executionService.claimExecution(
                        executionId
                );
            });

            Future<Boolean> secondClaim = executor.submit(() -> {

                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timed out waiting to start second claim"
                    );
                }

                return executionService.claimExecution(
                        executionId
                );
            });

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Both threads should be ready"
            );

            start.countDown();

            boolean firstResult =
                    firstClaim.get(15, TimeUnit.SECONDS);

            boolean secondResult =
                    secondClaim.get(15, TimeUnit.SECONDS);

            assertTrue(
                    firstResult ^ secondResult,
                    "Exactly one thread should claim the execution"
            );

            Execution updatedExecution =
                    executionRepository.findById(executionId)
                            .orElseThrow();

            assertEquals(
                    ExecutionStatus.RUNNING,
                    updatedExecution.getStatus()
            );

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            5,
                            TimeUnit.SECONDS
                    ),
                    "Executor should terminate"
            );
        }
    }
}
