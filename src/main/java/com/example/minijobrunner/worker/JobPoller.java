package com.example.minijobrunner.worker;

import com.example.minijobrunner.core.Job;
import com.example.minijobrunner.report.ReportJobHandler;
import com.example.minijobrunner.report.ReportRequest;
import com.example.minijobrunner.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class JobPoller {

  private final JobRepository jobRepository;
  private final ReportJobHandler reportJobHandler;
  private final JsonMapper jsonMapper;

  @Scheduled(fixedDelayString =
      "${mini-job-runner.poll-interval-ms:1000}")
  public void poll() {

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
    log.debug("Job started [{}]", job.id());

    String result;

    try {
      result = switch (job.type()) {
        case REPORT -> {
          ReportRequest request = jsonMapper.readValue(
              job.payload(),
              ReportRequest.class
          );

          yield reportJobHandler.handle(request);
        }
      };
    } catch (Exception e) {
      log.error("Job failed [{}]", job.id(), e);

      jobRepository.markFailed(job.id(), e.toString());
      return;
    }

    jobRepository.markSucceeded(job.id(), result);

    log.debug("Job succeeded [{}]", job.id());
  }
}