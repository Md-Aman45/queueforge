
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.execution.repository.ExecutionRepository;
import io.github.mdaman45.queueforge.jobservice.job.entity.Job;
import io.github.mdaman45.queueforge.jobservice.job.repository.JobRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExecutionServiceTest {

    @Mock
    private ExecutionRepository executionRepository;

    @Mock
    private JobRepository jobRepository;

    @Mock
    private ExecutionRetryService executionRetryService;

    @Mock
    private ExecutionDispatcher executionDispatcher;

    private ExecutionService executionService;

    @BeforeEach
    void setUp() {

        executionService = new ExecutionService(
                executionRepository,
                jobRepository,
                executionRetryService,
                executionDispatcher
        );
    }

    @AfterEach
    void tearDown() {

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldCreateExecutionService() {

        assertNotNull(executionService);
    }

    @Test
    void shouldDispatchInitialExecutionAfterTransactionCommit() {

        TransactionSynchronizationManager.initSynchronization();

        Job job = new Job();

        Execution savedExecution =
                new Execution(
                        job,
                        ExecutionStatus.STARTED,
                        1
                );

        when(executionRepository.save(any(Execution.class)))
                .thenReturn(savedExecution);

        Execution result =
                executionService.createInitialExecution(job);

        assertNotNull(result);

        // Dispatch must not happen before transaction commit.
        verify(executionDispatcher, never())
                .dispatch(savedExecution);

        // Simulate the transaction's after-commit callback.
        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();

        synchronizations.forEach(
                TransactionSynchronization::afterCommit
        );

        verify(executionDispatcher)
                .dispatch(savedExecution);
    }
}
