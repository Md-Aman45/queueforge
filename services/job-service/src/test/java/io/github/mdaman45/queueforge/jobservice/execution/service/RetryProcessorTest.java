
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.execution.repository.ExecutionRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RetryProcessorTest {

    @Mock
    private ExecutionRepository executionRepository;

    @Mock
    private ExecutionDispatcher executionDispatcher;

    @InjectMocks
    private RetryProcessor retryProcessor;

    @Test
    void shouldClaimAndDispatchDueRetryExecution() {

        String executionId = "execution-123";

        Execution candidateExecution = mock(Execution.class);
        Execution claimedExecution = mock(Execution.class);

        when(candidateExecution.getId())
                .thenReturn(executionId);

        when(executionRepository
                .findByStatusAndNextAttemptAtLessThanEqual(
                        eq(ExecutionStatus.WAITING_FOR_RETRY),
                        any(Instant.class)
                ))
                .thenReturn(List.of(candidateExecution));

        when(executionRepository.claimDueRetry(
                eq(executionId),
                eq(ExecutionStatus.WAITING_FOR_RETRY),
                eq(ExecutionStatus.STARTED),
                any(Instant.class),
                any(Instant.class)
        )).thenReturn(1);

        when(executionRepository.findById(executionId))
                .thenReturn(Optional.of(claimedExecution));

        retryProcessor.processDueRetries();

        verify(executionRepository)
                .claimDueRetry(
                        eq(executionId),
                        eq(ExecutionStatus.WAITING_FOR_RETRY),
                        eq(ExecutionStatus.STARTED),
                        any(Instant.class),
                        any(Instant.class)
                );

        verify(executionRepository)
                .findById(executionId);

        verify(executionDispatcher)
                .dispatch(claimedExecution);

        verify(executionRepository, never())
                .save(any(Execution.class));
    }

    @Test
    void shouldDoNothingWhenNoRetryIsDue() {

        when(executionRepository
                .findByStatusAndNextAttemptAtLessThanEqual(
                        eq(ExecutionStatus.WAITING_FOR_RETRY),
                        any(Instant.class)
                ))
                .thenReturn(List.of());

        retryProcessor.processDueRetries();

        verify(executionRepository, never())
                .claimDueRetry(
                        any(),
                        any(),
                        any(),
                        any(),
                        any()
                );

        verify(executionDispatcher, never())
                .dispatch(any(Execution.class));
    }

    @Test
    void shouldNotDispatchWhenRetryIsAlreadyClaimed() {

        String executionId = "execution-123";

        Execution candidateExecution = mock(Execution.class);

        when(candidateExecution.getId())
                .thenReturn(executionId);

        when(executionRepository
                .findByStatusAndNextAttemptAtLessThanEqual(
                        eq(ExecutionStatus.WAITING_FOR_RETRY),
                        any(Instant.class)
                ))
                .thenReturn(List.of(candidateExecution));

        when(executionRepository.claimDueRetry(
                eq(executionId),
                eq(ExecutionStatus.WAITING_FOR_RETRY),
                eq(ExecutionStatus.STARTED),
                any(Instant.class),
                any(Instant.class)
        )).thenReturn(0);

        retryProcessor.processDueRetries();

        verify(executionRepository)
                .claimDueRetry(
                        eq(executionId),
                        eq(ExecutionStatus.WAITING_FOR_RETRY),
                        eq(ExecutionStatus.STARTED),
                        any(Instant.class),
                        any(Instant.class)
                );

        verify(executionRepository, never())
                .findById(executionId);

        verify(executionDispatcher, never())
                .dispatch(any(Execution.class));
    }
}
