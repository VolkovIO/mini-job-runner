package com.example.minijobrunner;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public class MiniJobRunner implements AutoCloseable {

  private final Map<UUID, JobStatus> statuses = new ConcurrentHashMap<>();
  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  public UUID enqueue(Callable<String> action) {
    Objects.requireNonNull(action, "action");

    UUID id = UUID.randomUUID();
    statuses.put(id, JobStatus.PENDING);

    try {
      executor.submit(() -> runJob(id, action));
    } catch (RejectedExecutionException e) {
      statuses.remove(id);
      throw e;
    }

    return id;
  }

  public JobStatus getStatus(UUID jobId) {
    Objects.requireNonNull(jobId, "Job ID must not be null");

    JobStatus status = statuses.get(jobId);
    if (status == null) {
      throw new IllegalArgumentException("Unknown job: " + jobId);
    }

    return status;
  }

  private String runJob(UUID jobId, Callable<String> action) throws Exception {
    statuses.put(jobId, JobStatus.RUNNING);

    try {
      String result = action.call();

      statuses.put(jobId, JobStatus.SUCCEEDED);
      return result;
    } catch (Exception e) {
      statuses.put(jobId, JobStatus.FAILED);

      System.out.println("Job failed [" + jobId + "]: " + e);

      throw e;
    }
  }

  @Override
  public void close() {
    executor.close();
  }
}