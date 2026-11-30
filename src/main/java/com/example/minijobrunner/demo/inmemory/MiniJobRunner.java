package com.example.minijobrunner.demo.inmemory;

import com.example.minijobrunner.core.JobNotFoundException;
import com.example.minijobrunner.core.JobSnapshot;
import com.example.minijobrunner.core.JobStatus;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class MiniJobRunner implements AutoCloseable {

  private final Map<UUID, JobSnapshot> jobs = new ConcurrentHashMap<>();
  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  public UUID enqueue(Callable<String> action) {
    Objects.requireNonNull(action, "action");

    UUID id = UUID.randomUUID();
    jobs.put(id, new JobSnapshot(id, JobStatus.PENDING, null, null));

    try {
      executor.submit(() -> runJob(id, action));
    } catch (RejectedExecutionException e) {
      jobs.remove(id);
      throw e;
    }

    return id;
  }

  public JobSnapshot getJob(UUID jobId) {
    Objects.requireNonNull(jobId, "Job ID must not be null");

    JobSnapshot jobSnapshot = jobs.get(jobId);

    if (jobSnapshot == null) {
      throw new JobNotFoundException(jobId);
    }

    return jobSnapshot;
  }

  public JobStatus getStatus(UUID jobId) {
    return getJob(jobId).status();
  }

  private String runJob(UUID jobId, Callable<String> action) throws Exception {
    jobs.put(jobId, new JobSnapshot(jobId, JobStatus.RUNNING, null, null));
    log.debug("Job started [{}]", jobId);

    try {
      String result = action.call();
      jobs.put(jobId, new JobSnapshot(jobId, JobStatus.SUCCEEDED, result, null));
      return result;
    } catch (Exception e) {
      jobs.put(jobId, new JobSnapshot(jobId, JobStatus.FAILED, null, e.toString()));
      log.error("Job failed [{}]", jobId, e);
      throw e;
    }
  }

  @Override
  public void close() {
    executor.close();
  }
}