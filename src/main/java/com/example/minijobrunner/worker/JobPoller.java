package com.example.minijobrunner.worker;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JobPoller {

  private final JobWorker jobWorker;
  private final ExecutorService jobExecutor;

  public JobPoller(
      JobWorker jobWorker,
      @Qualifier("boundedJobExecutor") ExecutorService jobExecutor
  ) {
    this.jobWorker = jobWorker;
    this.jobExecutor = jobExecutor;
  }

  @Scheduled(fixedDelayString = "${mini-job-runner.poll-interval-ms:1000}")
  public void poll() {
    try {
      jobExecutor.execute(jobWorker::runNextJob);
    } catch (RejectedExecutionException e) {
      // При переполнении потоков и очереди, задача отвергается
      log.warn("Job execution submission rejected");
    }
  }
}