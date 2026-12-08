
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class RetryProcessorConcurrencyIntegrationTest {

    @Autowired
    private RetryProcessor retryProcessor;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ExecutionRepository executionRepository;

    @MockitoSpyBean
    private ExecutionDispatcher executionDispatcher;

    @MockitoBean
    private RetryScheduler retryScheduler;

    @Test
    void shouldDispatchDueRetryOnlyOnceWhenProcessorsRunConcurrently()
            throws Exception {

        // Arrange: create a job with a retry policy.
        RetryPolicy retryPolicy =
                new RetryPolicy(
                        3,
                        true,
                        5,
                        BackoffStrategy.FIXED
                );

        Job job =
                new Job(
                        "Concurrent Retry Integration Test",
                        JobType.COMMUNICATION,
                        JobStatus.RETRYING,
                        retryPolicy
                );

        Job savedJob = jobRepository.save(job);

        // Create an execution that is due for retry.
        Execution execution =
                new Execution(
                        savedJob,
                        ExecutionStatus.WAITING_FOR_RETRY,
                        2
                );

        execution.setNextAttemptAt(
                Instant.now().minusSeconds(10)
        );

        Execution savedExecution =
                executionRepository.saveAndFlush(execution);

        // Synchronize both processor threads before starting them.
        CountDownLatch processorsReady =
                new CountDownLatch(2);

        CountDownLatch startProcessors =
                new CountDownLatch(1);

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {

            Future<?> firstProcessor =
                    executor.submit(() -> {
                        processorsReady.countDown();

                        try {
                            if (!startProcessors.await(
                                    10,
                                    TimeUnit.SECONDS
                            )) {
                                throw new IllegalStateException(
                                        "Processor start signal timed out"
                                );
                            }

                            retryProcessor.processDueRetries();

                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();

                            throw new IllegalStateException(
                                    "First processor was interrupted",
                                    exception
                            );
                        }
                    });

            Future<?> secondProcessor =
                    executor.submit(() -> {
                        processorsReady.countDown();

                        try {
                            if (!startProcessors.await(
                                    10,
                                    TimeUnit.SECONDS
                            )) {
                                throw new IllegalStateException(
                                        "Processor start signal timed out"
                                );
                            }

                            retryProcessor.processDueRetries();

                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();

                            throw new IllegalStateException(
                                    "Second processor was interrupted",
                                    exception
                            );
                        }
                    });

            // Ensure both threads are ready.
            assertTrue(
                    processorsReady.await(10, TimeUnit.SECONDS),
                    "Both processors should be ready"
            );

            // Release both processors simultaneously.
            startProcessors.countDown();

            // Wait for both processor executions to finish.
            firstProcessor.get(15, TimeUnit.SECONDS);
            secondProcessor.get(15, TimeUnit.SECONDS);

        } finally {

            // Prevent threads from remaining blocked if the test fails.
            startProcessors.countDown();

            executor.shutdownNow();

            executor.awaitTermination(10, TimeUnit.SECONDS);
        }

        // Assert: only one processor should dispatch this execution.
        verify(executionDispatcher, times(1))
                .dispatch(
                        argThat(dispatchedExecution ->
                                dispatchedExecution.getId().equals(
                                        savedExecution.getId()
                                )
                        )
                );
    }
}
