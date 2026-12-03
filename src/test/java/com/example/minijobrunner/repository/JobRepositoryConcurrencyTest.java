package com.example.minijobrunner.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.minijobrunner.core.JobStatus;
import com.example.minijobrunner.core.JobType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
    classes = {
        JobRepository.class,
        JobRepositoryConcurrencyTest.Config.class
    },
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@ActiveProfiles("test")
class JobRepositoryConcurrencyTest {

  @TestConfiguration(proxyBeanMethods = false)
  @EnableAutoConfiguration
  static class Config {

  }

  @Autowired
  private JobRepository jobRepository;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  /**
   * Verifies that only one worker can successfully claim a pending job when multiple workers
   * attempt to claim the same job concurrently.
   *
   * <p>This integration test uses a real PostgreSQL database to verify
   * the atomicity of the PENDING -> RUNNING state transition.
   *
   * <p>Test scenario:
   *
   * <ol>
   *   <li>Create a single job with PENDING status in the test database.</li>
   *   <li>Create a fixed thread pool with four worker threads.</li>
   *   <li>Submit four tasks that attempt to claim the same job ID.</li>
   *   <li>Wait until all workers are ready.</li>
   *   <li>Release all workers using a shared start signal.</li>
   *   <li>Collect the results of all claim attempts.</li>
   *   <li>Verify that exactly one attempt succeeded.</li>
   *   <li>Verify that the job status in the database is RUNNING.</li>
   *   <li>Close the executor and delete the test job.</li>
   * </ol>
   *
   * <p>Thread coordination:
   *
   * <ul>
   *   <li>{@code ready} is a CountDownLatch initialized with the worker
   *       count. Each worker decrements it to notify the test thread
   *       that it is ready to start.</li>
   *
   *   <li>{@code start} is a CountDownLatch initialized with one.
   *       All workers wait on this latch until the test thread
   *       releases them by calling countDown().</li>
   * </ul>
   *
   * <p>Using two latches allows workers to start their claim attempts
   * as close together as possible, increasing the likelihood of
   * concurrent database access without relying on Thread.sleep().
   *
   * <p>Each worker returns a Boolean result through a Future:
   *
   * <ul>
   *   <li>{@code true} - the worker successfully claimed the job.</li>
   *   <li>{@code false} - another worker has already claimed the job.</li>
   * </ul>
   *
   * <p>An example of a valid result is:
   *
   * <pre>
   * Worker 1: false
   * Worker 2: true
   * Worker 3: false
   * Worker 4: false
   *
   * Successful claims: 1
   * Final job status: RUNNING
   * </pre>
   *
   * <p>The identity of the winning worker is intentionally unspecified.
   * Thread execution order depends on scheduling and database contention.
   *
   * <p>Concurrency safety is provided by the conditional SQL update:
   *
   * <pre>
   * UPDATE jobs
   * SET status = 'RUNNING'
   * WHERE id = ?
   *   AND status = 'PENDING'
   * </pre>
   *
   * <p>If multiple workers attempt to update the same pending job,
   * PostgreSQL ensures that only one can successfully perform
   * this state transition under the expected transaction settings.
   *
   * <p>The test uses timeouts to limit individual waiting operations.
   * The start latch is released in a finally block to prevent workers
   * from remaining blocked if test preparation fails.
   *
   * <p>The executor is closed before the test job is deleted,
   * ensuring that no test worker is still accessing the record.
   *
   * <p>Important limitations:
   *
   * <ul>
   *   <li>The test verifies atomic job claiming, not job execution.</li>
   *   <li>It does not guarantee simultaneous execution of SQL queries.</li>
   *   <li>It does not verify exactly-once business execution.</li>
   *   <li>Individual timeouts do not guarantee a bounded executor
   *       shutdown time.</li>
   * </ul>
   *
   * @throws InterruptedException if the test thread is interrupted while waiting for workers or
   *                              their results
   * @throws ExecutionException   if a worker fails with an exception
   * @throws TimeoutException     if a worker result is not available within the specified timeout
   */
  @Test
  void shouldAllowOnlyOneWorkerToClaimJob()
      throws InterruptedException, ExecutionException, TimeoutException {

    UUID jobId = UUID.randomUUID();

    jobRepository.insert(
        jobId,
        JobType.REPORT,
        """
            {"name": "sales"}
            """
    );

    int workerCount = 4;

    // Synchronize worker readiness and execution start.
    var ready = new CountDownLatch(workerCount);
    var start = new CountDownLatch(1);

    List<Future<Boolean>> futures = new ArrayList<>();

    try (var executor = Executors.newFixedThreadPool(workerCount)) {

      try {
        // Submit concurrent claim attempts.
        for (int i = 0; i < workerCount; i++) {
          Future<Boolean> claimFuture = executor.submit(() -> {
            ready.countDown();

            if (!start.await(10, TimeUnit.SECONDS)) {
              throw new IllegalStateException("Start signal timeout");
            }

            return jobRepository.markRunning(jobId);
          });

          futures.add(claimFuture);
        }

        // Wait until all workers are ready.
        assertTrue(
            ready.await(5, TimeUnit.SECONDS),
            "All workers must be ready"
        );

      } finally {
        // Always release workers before closing the executor.
        start.countDown();
      }

      // Collect claim results.
      int successfulClaims = 0;

      for (Future<Boolean> future : futures) {
        if (future.get(10, TimeUnit.SECONDS)) {
          successfulClaims++;
        }
      }

      // Verify that exactly one worker claimed the job.
      assertEquals(1, successfulClaims);

      assertEquals(
          JobStatus.RUNNING,
          jobRepository.findById(jobId).orElseThrow().status()
      );

    } finally {
      // Remove the test job after all workers have completed.
      jdbcTemplate.update(
          "DELETE FROM jobs WHERE id = ?",
          jobId
      );
    }
  }
}
