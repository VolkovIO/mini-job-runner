package com.example.minijobrunner.demo.concurrency;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Demonstrates how ThreadPoolExecutor manages worker threads, a bounded task queue, and task
 * rejection.
 * <p>
 * Pool configuration: - Core pool size: 2 - Maximum pool size: 4 - Queue capacity: 2 - Keep-alive
 * time: 30 seconds - Rejection policy: AbortPolicy
 * <p>
 * Seven tasks are submitted to demonstrate the execution strategy:
 * <p>
 * 1. Tasks 1 and 2 create core worker threads. 2. Tasks 3 and 4 are placed into the queue. 3. Tasks
 * 5 and 6 create additional worker threads because the queue is full. 4. Task 7 is rejected because
 * both the pool and queue are full.
 * <p>
 * CountDownLatch prevents tasks from completing during submission, making the pool saturation
 * scenario deterministic.
 * <p>
 * After the latch is released, worker threads complete their current tasks and process the
 * remaining queued tasks.
 * <p>
 * Key concepts: - Core and maximum pool sizes - Bounded BlockingQueue - Task rejection and
 * RejectedExecutionException - Thread reuse - Cooperative cancellation and interruption handling -
 * Graceful executor shutdown using try-with-resources
 * <p>
 * Note: FIFO ordering within the queue does not guarantee FIFO execution across the entire thread
 * pool.
 * <p>
 * MiniJobRunner v0.3.0 - Java Concurrency Fundamentals.
 */
public class ThreadPoolDemo {

  static void main() {
    var allowFinish = new CountDownLatch(1);

    try (var executor = new ThreadPoolExecutor(
        2,
        4, // Доп. 2 потока стартанут, только когда очередь будет заполнена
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
                return; // Завершение текущей задачи
              }
              System.out.println("End task " + taskId);
            });

            // TODO: Print the pool size and the queue size.
            System.out.println(
                "PoolSize: " + executor.getPoolSize() + "  QueueSize: " + executor.getQueue()
                    .size());
            executor.getPoolSize();
          } catch (RejectedExecutionException e) {
            System.out.println("REJECTED " + taskId + " task.");
          }
        }

        System.out.println(
            "PoolSize: " + executor.getPoolSize() + "  QueueSize: " + executor.getQueue().size());
        executor.getPoolSize();
      } finally {
        // Release tasks before closing the executor.
        allowFinish.countDown();
      }
    }

    System.out.println("Experiment finished");
  }

}
