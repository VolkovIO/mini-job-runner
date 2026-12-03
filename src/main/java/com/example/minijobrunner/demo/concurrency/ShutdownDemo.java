package com.example.minijobrunner.demo.concurrency;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Demonstrates the two-phase shutdown of an ExecutorService.
 *
 * <p>The executor runs a single task that simulates long-running work using
 * Thread.sleep(). The main thread requests shutdown immediately after submitting the task and waits
 * for the executor to terminate.
 *
 * <p>Phase 1: graceful shutdown.
 * <ul>
 *   <li>shutdown() rejects new submissions but allows accepted tasks to finish.</li>
 *   <li>awaitTermination() waits for up to 10 seconds for termination.</li>
 * </ul>
 *
 * <p>Phase 2: interruption-based shutdown, if the first timeout expires.
 * <ul>
 *   <li>shutdownNow() attempts to interrupt running tasks and removes queued tasks.</li>
 *   <li>Thread.sleep() responds to interruption by throwing InterruptedException.</li>
 *   <li>The worker restores its interrupt status and exits the task.</li>
 *   <li>The main thread waits for up to another 5 seconds.</li>
 * </ul>
 *
 * <p>Run the demo with two different task durations:
 * <ul>
 *   <li>5 seconds: the task should complete normally within the grace period.</li>
 *   <li>15 seconds: the task should be interrupted after the first timeout.</li>
 * </ul>
 *
 * <p>If the main thread itself is interrupted while waiting, it requests
 * immediate shutdown and restores its own interrupt status.
 *
 * <p>Try-with-resources is intentionally avoided because ExecutorService.close()
 * waits for termination without a caller-defined timeout. The finally block
 * provides a fallback shutdown request if the executor has not terminated.
 *
 * <p>Important: shutdownNow() is a best-effort cancellation request, not a
 * guarantee of termination. Tasks that ignore interruption may keep running.
 * The two timeouts bound the explicit waits, not the entire JVM shutdown time.
 *
 * <p>MiniJobRunner v0.3.0 - Java Concurrency Fundamentals.
 */
public class ShutdownDemo {

  static void main() {
    // Use 5_000 for normal completion or 15_000 to trigger interruption.
    long taskDurationMs = 15_000;

    var executor = Executors.newSingleThreadExecutor();

    try {
      executor.execute(() -> {
        System.out.println("Task started");

        try {
          Thread.sleep(taskDurationMs);
          System.out.println("Task completed");

        } catch (InterruptedException e) {
          System.out.println("Task interrupted");
          Thread.currentThread().interrupt();
        }
      });

      // Phase 1: stop accepting new tasks and allow accepted tasks to finish.
      executor.shutdown();
      System.out.println("Shutdown requested");

      if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
        // Phase 2: request interruption when the grace period expires.
        System.out.println("Shutdown timeout; requesting interruption");
        executor.shutdownNow();

        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
          System.err.println("Executor did not terminate within the timeout");
        }
      }

    } catch (InterruptedException e) {
      // The main thread was interrupted while waiting for termination.
      System.out.println("Main thread interrupted");
      executor.shutdownNow();
      Thread.currentThread().interrupt();

    } finally {
      // Request shutdown again if the executor has not terminated yet.
      if (!executor.isTerminated()) {
        executor.shutdownNow();
      }

      System.out.println("Terminated: " + executor.isTerminated());
    }
  }
}
