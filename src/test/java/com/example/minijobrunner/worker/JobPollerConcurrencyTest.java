package com.example.minijobrunner.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.minijobrunner.config.JobExecutorConfiguration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class JobPollerConcurrencyTest {

  /**
   * Verifies that the job poller supports concurrent execution and respects the configured worker
   * limit without buffering additional commands.
   *
   * <p>The test uses the real JobPoller and the real executor created by
   * JobExecutorConfiguration. JobWorker is mocked to simulate long-running work without starting
   * Spring or connecting to PostgreSQL.
   *
   * <p>Test scenario:
   * <ol>
   *   <li>Call poll() to submit work to the four worker threads.</li>
   *   <li>Wait until all four workers have entered runNextJob().</li>
   *   <li>Keep all workers busy using a shared release signal.</li>
   *   <li>Call poll() again while every worker is occupied.</li>
   *   <li>Verify that the second call returns normally and no commands
   *       are stored in the executor queue.</li>
   *   <li>Release the workers and close the executor.</li>
   *   <li>Verify that exactly four worker invocations occurred and no
   *       worker timed out or was interrupted while waiting.</li>
   * </ol>
   *
   * <p>Thread coordination:
   * <ul>
   *   <li>{@code started}: initialized with the expected worker count.
   *       Each worker decrements it when entering the mocked method.
   *       The test thread waits until all four workers have started.</li>
   *   <li>{@code release}: initialized with one. Workers wait on this
   *       latch so that they cannot finish before the overload check.</li>
   * </ul>
   *
   * <p>These latches make the saturation scenario reproducible without
   * relying on Thread.sleep() or measuring execution speed. The order
   * in which individual workers start is intentionally unspecified.
   *
   * <p>With a SynchronousQueue and AbortPolicy, additional submissions
   * are rejected when all workers are busy. JobPoller handles the
   * rejection and stops submitting commands until the next polling cycle.
   *
   * <p>An AtomicBoolean communicates waiting failures from worker threads
   * to the test thread. This is necessary because JobPoller uses execute(),
   * which does not return a Future for collecting worker exceptions.
   *
   * <p>The release latch is always opened in a finally block before the
   * executor is closed, including when an assertion fails. Verification
   * of the final invocation count takes place after all accepted commands
   * have completed, so delayed invocations cannot escape detection.
   *
   * <p>The waiting timeouts are safeguards, not performance requirements.
   * They do not impose an overall deadline on executor.close().
   *
   * <p>Expected result: four concurrent worker invocations, zero buffered
   * commands, and exactly four total invocations after shutdown.
   *
   * <p>Scope: this test checks the poller and executor admission behavior.
   * It does not execute real job handlers or verify database state changes,
   * atomic job claiming, or exactly-once business execution.
   *
   * @throws InterruptedException if the test thread is interrupted while waiting for the workers to
   *                              start
   */
  @Test
  void shouldLimitConcurrentJobExecution() throws InterruptedException {
    int workerCount = 4;

    var started = new CountDownLatch(workerCount);
    var release = new CountDownLatch(1);
    var workerWaitFailed = new AtomicBoolean(false);

    JobWorker jobWorker = mock(JobWorker.class);

    // Simulate long-running work and report waiting failures.
    doAnswer(invocation -> {
      started.countDown();

      try {
        if (!release.await(10, TimeUnit.SECONDS)) {
          workerWaitFailed.set(true);
        }
      } catch (InterruptedException e) {
        workerWaitFailed.set(true);
        Thread.currentThread().interrupt();
      }

      return null;
    }).when(jobWorker).runNextJob();

    var configuration = new JobExecutorConfiguration();

    try (var executor = configuration.boundedJobExecutor()) {
      var jobPoller = new JobPoller(jobWorker, executor);

      try {
        // Start the first batch of worker commands.
        jobPoller.poll();

        // Ensure that all workers are occupied before testing overload.
        assertTrue(
            started.await(5, TimeUnit.SECONDS),
            "All workers must start executing"
        );

        // Attempt to submit more work while the pool is saturated.
        jobPoller.poll();

        // Additional commands must not be buffered in memory.
        assertEquals(
            0,
            executor.getQueue().size(),
            "No commands should be queued when all workers are busy"
        );
      } finally {
        // Release workers even if an assertion fails.
        release.countDown();
      }
    }

    // Check failures that occurred in the worker threads.
    assertFalse(workerWaitFailed.get(), "Workers must complete without waiting failures");

    // Verify the final invocation count after the executor has terminated.
    verify(jobWorker, times(workerCount)).runNextJob();
  }
}
