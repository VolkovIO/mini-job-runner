package com.example.minijobrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

class MiniJobRunnerTest {

  @Test
  void shouldMarkSuccessfulJobAsSucceeded() {
    var runner = new MiniJobRunner();
    UUID jobId;

    try (runner) {
      jobId = runner.enqueue(() -> "Report generated");
    }

    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(jobId));
  }

  @Test
  void shouldMarkFailedJobAndContinueWithNextJob() {
    var runner = new MiniJobRunner();
    UUID failedJobId;
    UUID successfulJobId;

    try (runner) {
      failedJobId = runner.enqueue(() -> {
        throw new IllegalStateException("Report generation failed");
      });

      successfulJobId = runner.enqueue(() -> "Report generated");
    }

    assertEquals(JobStatus.FAILED, runner.getStatus(failedJobId));
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(successfulJobId));
  }

  @Test
  void shouldAssignDifferentIdsToRepeatedAction() {
    Callable<String> action = () -> "Same report";
    var runner = new MiniJobRunner();
    UUID firstId;
    UUID secondId;

    try (runner) {
      firstId = runner.enqueue(action);
      secondId = runner.enqueue(action);
    }

    assertNotEquals(firstId, secondId);
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(firstId));
    assertEquals(JobStatus.SUCCEEDED, runner.getStatus(secondId));
  }
}