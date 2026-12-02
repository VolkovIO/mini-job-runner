package com.example.minijobrunner.worker;

import com.example.minijobrunner.core.Job;
import com.example.minijobrunner.core.JobType;
import com.example.minijobrunner.handler.CallableTaskJobHandler;
import com.example.minijobrunner.handler.CallableTaskJobRequest;
import com.example.minijobrunner.handler.EmailJobHandler;
import com.example.minijobrunner.handler.EmailJobRequest;
import com.example.minijobrunner.handler.ReportJobHandler;
import com.example.minijobrunner.handler.ReportJobRequest;
import com.example.minijobrunner.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class JobWorker {

  private final JobRepository jobRepository;
  private final ReportJobHandler reportJobHandler;
  private final EmailJobHandler emailJobHandler;
  private final CallableTaskJobHandler callableTaskJobHandler;
  private final JsonMapper jsonMapper;

  public void runNextJob() {
    // Find and claim the next pending job.
    // Execute the job if the claim succeeds.
    var pendingJob = jobRepository.findNextPending();

    if (pendingJob.isEmpty()) {
      return;
    }

    Job job = pendingJob.get();

    if (!jobRepository.markRunning(job.id())) {
      return;
    }

    execute(job);
  }

  private void execute(Job job) {
    // Execute the appropriate job handler.
    // Persist the execution result.
    log.debug("Job started [{}]", job.id());

    String result;

    try {
      result = switch (JobType.valueOf(job.type())) {
        case REPORT -> {
          ReportJobRequest reportJobRequest = jsonMapper.readValue(
              job.payload(),
              ReportJobRequest.class
          );
          yield reportJobHandler.handle(reportJobRequest);
        }

        case SEND_EMAIL -> {
          EmailJobRequest emailJobRequest = jsonMapper.readValue(
              job.payload(),
              EmailJobRequest.class
          );
          yield emailJobHandler.handle(emailJobRequest);
        }

        case CALL_TASK -> {
          CallableTaskJobRequest callableTaskJobRequest = jsonMapper.readValue(
              job.payload(),
              CallableTaskJobRequest.class
          );
          yield callableTaskJobHandler.handle(callableTaskJobRequest);
        }
      };
    } catch (InterruptedException e) {
      try {
        log.warn("Job interrupted [{}]", job.id(), e);

        jobRepository.markFailed(job.id(), e.toString());

      } finally {
        Thread.currentThread().interrupt();
      }
      return;

    } catch (Exception e) {
      log.error("Job failed [{}]", job.id(), e);

      jobRepository.markFailed(job.id(), e.toString());
      return;
    }

    jobRepository.markSucceeded(job.id(), result);

    log.debug("Job succeeded [{}]", job.id());
  }
}
