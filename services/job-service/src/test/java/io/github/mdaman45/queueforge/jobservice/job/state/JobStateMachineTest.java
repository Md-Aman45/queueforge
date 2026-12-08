
package io.github.mdaman45.queueforge.jobservice.job.state;

import io.github.mdaman45.queueforge.jobservice.job.enums.JobStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JobStateMachineTest {

    @Test
    void shouldAllowAcceptedToRunning() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.ACCEPTED, JobStatus.RUNNING));
    }

    @Test
    void shouldAllowRunningToCompleted() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.RUNNING, JobStatus.COMPLETED));
    }

    @Test
    void shouldAllowRunningToFailed() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.RUNNING, JobStatus.FAILED));
    }

    @Test
    void shouldAllowRunningToRetrying() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.RUNNING, JobStatus.RETRYING));
    }

    @Test
    void shouldAllowFailedToRetrying() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.FAILED, JobStatus.RETRYING));
    }

    @Test
    void shouldAllowRetryingToRunning() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.RETRYING, JobStatus.RUNNING));
    }

    @Test
    void shouldAllowRetryingToDeadLetter() {
        assertTrue(JobStateMachine.isValidTransition(
                JobStatus.RETRYING, JobStatus.DEAD_LETTER));
    }

    @Test
    void shouldRejectCompletedToRunning() {
        assertFalse(JobStateMachine.isValidTransition(
                JobStatus.COMPLETED, JobStatus.RUNNING));
    }

    @Test
    void shouldRejectDeadLetterToRunning() {
        assertFalse(JobStateMachine.isValidTransition(
                JobStatus.DEAD_LETTER, JobStatus.RUNNING));
    }

    @Test
    void shouldRejectSameStatusTransition() {
        assertFalse(JobStateMachine.isValidTransition(
                JobStatus.RUNNING, JobStatus.RUNNING));
    }
}
