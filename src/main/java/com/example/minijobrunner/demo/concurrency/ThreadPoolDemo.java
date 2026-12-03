package com.example.minijobrunner.demo.concurrency;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Demonstrates thread-pool growth, bounded queuing, and rejected submissions.
 *
 * <p>Configuration:
 * <ul>
 *   <li>Two core threads and at most four worker threads.</li>
 *   <li>An ArrayBlockingQueue with room for two waiting commands.</li>
 *   <li>A 30-second keep-alive for workers above the core size.</li>
 *   <li>AbortPolicy, which reports rejection with RejectedExecutionException.</li>
 * </ul>
 *
 * <p>Seven tasks are submitted while a latch prevents accepted tasks from finishing:
 * <ol>
 *   <li>Tasks 1 and 2 create the core workers.</li>
 *   <li>Tasks 3 and 4 occupy the queue.</li>
 *   <li>Tasks 5 and 6 create additional workers because the queue is full.</li>
 *   <li>Task 7 is rejected because both the pool and the queue are full.</li>
 * </ol>
 *
 * <p>The latch makes this saturation scenario repeatable without timed sleeps.
 * It is released in a finally block before try-with-resources closes the executor.
 * Accepted tasks can then finish, and workers take the remaining queued commands.
 * Closing the executor waits for those accepted tasks to complete.
 *
 * <p>An interrupted task restores its interrupt flag and returns from its Runnable.
 * Restoring the flag alone would not skip the following normal-completion message.
 *
 * <p>Console lines from different threads can appear in different orders. FIFO
 * order inside the queue does not guarantee FIFO starts across the entire pool:
 * tasks 5 and 6 can start before queued tasks 3 and 4.
 *
 * <p>This standalone experiment uses a buffered queue to demonstrate pool growth.
 * The application worker pool uses SynchronousQueue with no command buffer.
 */
public class ThreadPoolDemo {

  static void main() {
    var allowFinish = new CountDownLatch(1);

    try (var executor = new ThreadPoolExecutor(
        2,
        4, // Additional workers are created only after the queue fills up.
        30,
        TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2),
        Thread.ofPlatform().name("demo-worker-", 1).factory(),
        new ThreadPoolExecutor.AbortPolicy()
    )) {
      try {
        for (int i = 1; i <= 7; i++) {
          final int taskId = i;
          try {
            executor.execute(() -> {
              System.out.println(
                  "Start task " + taskId + " ThreadName: " + Thread.currentThread().getName());
              try {
                allowFinish.await();
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return; // Finish this task without logging normal completion.
              }
              System.out.println("End task " + taskId);
            });

            // Observe admission decisions while accepted tasks remain blocked.
            System.out.println(
                "PoolSize: " + executor.getPoolSize() + "  QueueSize: " + executor.getQueue()
                    .size());
          } catch (RejectedExecutionException e) {
            System.out.println("REJECTED " + taskId + " task.");
          }
        }

        System.out.println(
            "PoolSize: " + executor.getPoolSize() + "  QueueSize: " + executor.getQueue().size());
      } finally {
        // Release tasks before closing the executor.
        allowFinish.countDown();
      }
    }

    System.out.println("Experiment finished");
  }

}
