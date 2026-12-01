package com.example.minijobrunner.worker;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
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
}