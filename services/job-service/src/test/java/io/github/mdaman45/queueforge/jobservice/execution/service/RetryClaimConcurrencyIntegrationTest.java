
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class RetryClaimConcurrencyIntegrationTest {

    @Autowired
    private ExecutionRepository executionRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldAllowOnlyOneProcessorToClaimSameRetry() throws Exception {

        RetryPolicy retryPolicy = new RetryPolicy(
                3,
                true,
                5,
                BackoffStrategy.FIXED
        );

        Job job = new Job(
                "Atomic Retry Claim Test",
                JobType.COMMUNICATION,
                JobStatus.RETRYING,
                retryPolicy
        );

        Job savedJob = jobRepository.save(job);

        Execution execution = new Execution(
                savedJob,
                ExecutionStatus.WAITING_FOR_RETRY,
                2
        );

        execution.setNextAttemptAt(
                Instant.now().minusSeconds(10)
        );

        Execution savedExecution =
                executionRepository.saveAndFlush(execution);

        String executionId = savedExecution.getId();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        TransactionTemplate transactionTemplate =
                new TransactionTemplate(transactionManager);

        Instant claimTime = Instant.now();

        try {

            Future<Integer> firstClaim = executor.submit(() -> {
                ready.countDown();
                start.await();

                return transactionTemplate.execute(status ->
                        executionRepository.claimDueRetry(
                                executionId,
                                ExecutionStatus.WAITING_FOR_RETRY,
                                ExecutionStatus.STARTED,
                                claimTime,
                                claimTime
                        )
                );
            });

            Future<Integer> secondClaim = executor.submit(() -> {
                ready.countDown();
                start.await();

                return transactionTemplate.execute(status ->
                        executionRepository.claimDueRetry(
                                executionId,
                                ExecutionStatus.WAITING_FOR_RETRY,
                                ExecutionStatus.STARTED,
                                claimTime,
                                claimTime
                        )
                );
            });

            // Wait until both transactions are ready.
            ready.await(10, TimeUnit.SECONDS);

            // Release both processors together.
            start.countDown();

            int firstResult = firstClaim.get(15, TimeUnit.SECONDS);
            int secondResult = secondClaim.get(15, TimeUnit.SECONDS);

            // Exactly one transaction must claim the retry.
            assertEquals(
                    1,
                    firstResult + secondResult,
                    "Only one processor should claim the retry"
            );

            assertEquals(
                    ExecutionStatus.STARTED,
                    executionRepository.findById(executionId)
                            .orElseThrow()
                            .getStatus()
            );

        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }
}
