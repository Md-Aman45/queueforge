
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.dto.JobExecutionMessage;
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

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;

import static io.github.mdaman45.queueforge.jobservice.config.RabbitMQConfig.EXECUTION_EXCHANGE;
import static io.github.mdaman45.queueforge.jobservice.config.RabbitMQConfig.EXECUTION_ROUTING_KEY;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest
class ExecutionDuplicateMessageIntegrationTest {

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ExecutionRepository executionRepository;

    @MockitoSpyBean
    private ExecutionOrchestrator executionOrchestrator;

    @MockitoSpyBean
    private CommunicationJobExecutor communicationJobExecutor;

    @Test
    void shouldExecuteOnlyOnceWhenDuplicateMessagesAreConsumed() {

        // Step 1: Create retry policy.
        RetryPolicy retryPolicy =
                new RetryPolicy(
                        3,
                        true,
                        5,
                        BackoffStrategy.FIXED
                );

        // Step 2: Create job.
        Job job =
                new Job(
                        "Duplicate Message Integration Test",
                        JobType.COMMUNICATION,
                        JobStatus.ACCEPTED,
                        retryPolicy
                );

        Job savedJob = jobRepository.save(job);

        // Step 3: Create initial execution.
        Execution execution =
                new Execution(
                        savedJob,
                        ExecutionStatus.STARTED,
                        1
                );

        execution.setStartedAt(Instant.now());

        Execution savedExecution =
                executionRepository.saveAndFlush(execution);

        String executionId = savedExecution.getId();

        // Step 4: Create one execution message.
        JobExecutionMessage message =
                new JobExecutionMessage(
                        executionId,
                        savedJob.getId(),
                        savedExecution.getAttemptNumber(),
                        savedJob.getJobType().name()
                );

        // Step 5: Publish the SAME message twice.
        rabbitTemplate.convertAndSend(
                EXECUTION_EXCHANGE,
                EXECUTION_ROUTING_KEY,
                message
        );

        rabbitTemplate.convertAndSend(
                EXECUTION_EXCHANGE,
                EXECUTION_ROUTING_KEY,
                message
        );

        // Step 6: Verify both messages reached the orchestrator.
        verify(executionOrchestrator, timeout(10000).times(2))
                .execute(argThat(receivedMessage ->
                        executionId.equals(receivedMessage.executionId())
                ));

        // Step 7: Verify the executor ran exactly once.
        verify(communicationJobExecutor, timeout(10000).times(1))
                .execute(argThat(receivedMessage ->
                        executionId.equals(receivedMessage.executionId())
                ));

        // Step 8: Verify final execution status.
        Execution updatedExecution =
                executionRepository.findById(executionId)
                        .orElse(null);

        assertNotNull(updatedExecution);

        assertEquals(
                ExecutionStatus.SUCCEEDED,
                updatedExecution.getStatus()
        );
    }
}
