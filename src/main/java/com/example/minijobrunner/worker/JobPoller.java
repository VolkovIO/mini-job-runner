package com.example.minijobrunner.worker;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JobPoller {

  private final JobWorker jobWorker;
  private final ThreadPoolExecutor jobExecutor;

  public JobPoller(
      JobWorker jobWorker,
      @Qualifier("boundedJobExecutor") ThreadPoolExecutor jobExecutor
  ) {
    this.jobWorker = jobWorker;
    this.jobExecutor = jobExecutor;
  }

  @Scheduled(fixedDelayString = "${mini-job-runner.poll-interval-ms:1000}")
  public void poll() {
    // Skip polling if the executor (or the app/Spring context) is shutting down.
    if (jobExecutor.isShutdown()) {
      return;
    }

    int maxSubmissions = jobExecutor.getMaximumPoolSize();

    for (int i = 0; i < maxSubmissions; i++) {
      try {
        jobExecutor.execute(jobWorker::runNextJob);
      } catch (RejectedExecutionException e) {
        // Stop submitting commands until the next polling cycle.
        log.debug("Job execution submission rejected");
        break;
      }
    }
  }

  @EventListener(ContextClosedEvent.class)
  public void stopAcceptingJobs() {
    log.info("Stopping job submissions");
    jobExecutor.shutdown();
  }

  @PreDestroy
  public void awaitWorkerTermination() {
    log.info("Waiting for job workers to terminate");

    jobExecutor.shutdown();

    try {
      if (!jobExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
        log.warn("Graceful shutdown timeout; interrupting job workers");
        jobExecutor.shutdownNow();

        if (!jobExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
          log.error("Job workers did not terminate");
          return;
        }
      }

      log.info("Job workers terminated");

    } catch (InterruptedException e) {
      log.warn("Shutdown waiting thread interrupted");
      jobExecutor.shutdownNow();
      Thread.currentThread().interrupt();
    }

  }
}