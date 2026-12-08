
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.entity.Execution;
import io.github.mdaman45.queueforge.jobservice.execution.enums.ExecutionStatus;
import io.github.mdaman45.queueforge.jobservice.execution.repository.ExecutionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class RetryProcessor {

    private final ExecutionRepository executionRepository;
    private final ExecutionDispatcher executionDispatcher;

    public RetryProcessor(
            ExecutionRepository executionRepository,
            ExecutionDispatcher executionDispatcher
    ) {
        this.executionRepository = executionRepository;
        this.executionDispatcher = executionDispatcher;
    }

    @Transactional
    public void processDueRetries() {

        Instant now = Instant.now();

        // Find executions whose retry time has arrived.
        List<Execution> dueExecutions =
                executionRepository
                        .findByStatusAndNextAttemptAtLessThanEqual(
                                ExecutionStatus.WAITING_FOR_RETRY,
                                now
                        );

        List<Execution> executionsToDispatch = new ArrayList<>();

        for (Execution execution : dueExecutions) {

            // Atomically claim the retry in the database.
            int claimed =
                    executionRepository.claimDueRetry(
                            execution.getId(),
                            ExecutionStatus.WAITING_FOR_RETRY,
                            ExecutionStatus.STARTED,
                            now,
                            now
                    );

            // Another processor may already have claimed it.
            if (claimed == 0) {
                continue;
            }

            // Reload because the bulk update clears the persistence context.
            Execution claimedExecution =
                    executionRepository.findById(execution.getId())
                            .orElseThrow(() ->
                                    new IllegalStateException(
                                            "Claimed execution not found: "
                                                    + execution.getId()
                                    )
                            );

            executionsToDispatch.add(claimedExecution);
        }

        // Dispatch only after the database transaction commits.
        if (!executionsToDispatch.isEmpty()) {

            List<Execution> dispatchAfterCommit =
                    List.copyOf(executionsToDispatch);

            if (TransactionSynchronizationManager.isSynchronizationActive()) {

                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {

                            @Override
                            public void afterCommit() {
                                dispatchAfterCommit.forEach(
                                        executionDispatcher::dispatch
                                );
                            }
                        }
                );

            } else {

                dispatchAfterCommit.forEach(
                        executionDispatcher::dispatch
                );
            }
        }
    }
}
