package com.example.minijobrunner.demo.inmemory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.minijobrunner.core.JobStatus;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies job execution, state transitions and runner lifecycle.
 * <p>
 * Assertions run in the test thread; submitted actions run in the worker thread.
 */
@DisplayName("MiniJobRunner tests")
class MiniJobRunnerTest {

  @Test
  void shouldMarkSuccessfulJobAsSucceeded() {
    var runner = new MiniJobRunner();
    UUID jobId;

    // Closing the runner waits for the job before we check its final status.
    try (runner) {
      jobId = runner.enqueue(() -> "Report generated");
    }

    var job = runner.getJob(jobId);
    // The snapshot contains the successful result and no error.
    Assertions.assertEquals(JobStatus.SUCCEEDED, job.status());
    assertEquals("Report generated", job.result());
    assertNull(job.error());
  }

  @Test
  void shouldMarkFailedJobAndContinueWithNextJob() {
    var runner = new MiniJobRunner();
    UUID failedJobId;
    UUID successfulJobId;

    try (runner) {
      // Fail one job deliberately, then submit another to check that execution continues.
      failedJobId = runner.enqueue(() -> {
        throw new IllegalStateException("Report generation failed");
      });

      successfulJobId = runner.enqueue(() -> "Report generated");
    }

    var failedJob = runner.getJob(failedJobId);
    // The snapshot contains error.
    assertEquals(JobStatus.FAILED, failedJob.status());
    assertNull(failedJob.result());
    assertEquals("java.lang.IllegalStateException: Report generation failed", failedJob.error());

    var successfulJob = runner.getJob(successfulJobId);
    // The snapshot contains the successful result and no error.
    assertEquals(JobStatus.SUCCEEDED, successfulJob.status());
    assertEquals("Report generated", successfulJob.result());
    assertNull(successfulJob.error());
  }

  @Test
  void shouldAssignDifferentIdsToRepeatedAction() {
    Callable<String> action = () -> "Same report";
    var runner = new MiniJobRunner();
    UUID firstId;
    UUID secondId;

    try (runner) {
      // Submit the same action twice: each submission must create a separate job.
      firstId = runner.enqueue(action);
      secondId = runner.enqueue(action);
    }

    // Check distinct IDs and successful completion of both submissions.
    assertNotEquals(firstId, secondId);
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(firstId));
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(secondId));
  }

  @Test
  void shouldExposeRunningStatusWhileJobIsBlocked() throws InterruptedException {
    // The worker signals that the handler has started.
    var started = new CountDownLatch(1);
    // The test thread signals that the handler may finish.
    var allowFinish = new CountDownLatch(1);
    var runner = new MiniJobRunner();

    UUID jobId;

    try (runner) {
      try {
        jobId = runner.enqueue(() -> {
          // RUNNING is set by the runner before this handler is called.
          started.countDown();

          // Wait for the test to allow completion; the timeout guards against a stuck test.
          if (!allowFinish.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Test did not allow the job to finish");
          }

          return "Report generated";
        });

        // Wait for actual handler entry before checking RUNNING.
        assertTrue(started.await(5, TimeUnit.SECONDS), "Job did not start within 5 seconds");

        assertEquals(JobStatus.RUNNING, runner.getStatus(jobId));
      } finally {
        // Release the worker before closing the runner, even if an assertion fails.
        allowFinish.countDown();
      }
    }

    // Closing the runner waits for the released handler to finish.
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(jobId));
  }

  @Test
  void shouldExposeRunningAndPendingStatuses() throws InterruptedException {
    // The worker signals that the first handler has started.
    var started = new CountDownLatch(1);
    // The test thread signals that the first handler may finish.
    var allowFinish = new CountDownLatch(1);
    var runner = new MiniJobRunner();

    UUID firstId;
    UUID secondId;

    try (runner) {
      try {
        firstId = runner.enqueue(() -> {
          // RUNNING is set by the runner before this handler is called.
          started.countDown();

          // Hold the only worker while the test checks the two job states.
          // The timeout prevents an endless wait if the release signal never arrives.
          if (!allowFinish.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Test did not allow the job to finish");
          }

          return "Report generated";
        });

        // The second job cannot start until the first job finishes.
        secondId = runner.enqueue(() -> "Second report generated");

        // The first handler must have started before we inspect either status.
        assertTrue(started.await(5, TimeUnit.SECONDS), "Job did not start within 5 seconds");

        // The first job occupies the only worker; the second waits in its queue.
        assertEquals(JobStatus.RUNNING, runner.getStatus(firstId));
        assertEquals(JobStatus.PENDING, runner.getStatus(secondId));
      } finally {
        // Release the worker before closing the runner, even if an assertion fails.
        allowFinish.countDown();
      }
    }

    // Closing the runner waits for both the released job and the queued job.
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(firstId));
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(secondId));
  }

  @Test
  void shouldRejectUnknownJobId() {
    try (var runner = new MiniJobRunner()) {
      UUID unknownJobId = UUID.randomUUID();

      // Report a missing job explicitly instead of dereferencing an absent snapshot.
      var error = assertThrows(
          IllegalArgumentException.class,
          () -> runner.getJob(unknownJobId)
      );

      assertEquals("Unknown job: " + unknownJobId, error.getMessage());
    }
  }

  @Test
  void shouldRejectJobsAfterClose() {
    var runner = new MiniJobRunner();
    runner.close();

    assertThrows(
        RejectedExecutionException.class,
        () -> runner.enqueue(() -> "Report")
    );
  }
}
