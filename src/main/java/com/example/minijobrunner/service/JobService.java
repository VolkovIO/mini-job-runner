package com.example.minijobrunner.service;

import com.example.minijobrunner.core.JobNotFoundException;
import com.example.minijobrunner.core.JobSnapshot;
import com.example.minijobrunner.core.JobType;
import com.example.minijobrunner.report.ReportRequest;
import com.example.minijobrunner.repository.JobRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {

  private final JobRepository jobRepository;
  private final JsonMapper jsonMapper;

  public UUID createJob(JobType type, ReportRequest payload) {
    UUID jobId = UUID.randomUUID();

    String json = jsonMapper.writeValueAsString(payload);

    jobRepository.insert(jobId, type, json);

    log.debug("Job created [{}], type={}", jobId, type);

    return jobId;
  }

  public JobSnapshot getJob(UUID jobId) {
    return jobRepository.findById(jobId)
        .map(JobSnapshot::from)
        .orElseThrow(() -> new JobNotFoundException(jobId));
  }

}