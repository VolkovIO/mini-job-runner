package com.example.minijobrunner.worker;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class JobPoller {

  private final JobWorker jobWorker;

  @Scheduled(fixedDelayString = "${mini-job-runner.poll-interval-ms:1000}")
  public void poll() {
    jobWorker.runNextJob();
  }
}