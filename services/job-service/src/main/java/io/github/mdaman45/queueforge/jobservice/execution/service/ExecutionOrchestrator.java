
package io.github.mdaman45.queueforge.jobservice.execution.service;

import io.github.mdaman45.queueforge.jobservice.execution.dto.JobExecutionMessage;

import org.springframework.stereotype.Service;

@Service
public class ExecutionOrchestrator {

    private final ExecutionService executionService;
    private final JobExecutorRegistry jobExecutorRegistry;

    public ExecutionOrchestrator(
            ExecutionService executionService,
            JobExecutorRegistry jobExecutorRegistry
    ) {
        this.executionService = executionService;
        this.jobExecutorRegistry = jobExecutorRegistry;
    }

    public void execute(JobExecutionMessage message) {

        // Step 1: Atomically claim the execution.
        // Only one consumer can successfully claim it.

        boolean claimed =
                executionService.claimExecution(
                        message.executionId()
                );

        // Step 2: Ignore duplicate deliveries.
        if (!claimed) {
            return;
        }

        // Step 3: Find the appropriate executor.
        JobExecutor executor =
                jobExecutorRegistry.getExecutor(message);

        // Step 4: Execute the actual job.
        try {

            executor.execute(message);

        } catch (Exception exception) {

            // Step 5: Handle actual execution failure.
            executionService.failExecution(
                    message.executionId()
            );

            throw exception;
        }

        // Step 6: Mark execution as completed.
        executionService.completeExecution(
                message.executionId()
        );
    }
}
