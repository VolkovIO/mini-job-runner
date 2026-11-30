package com.example.minijobrunner.service;

import com.example.minijobrunner.core.InvalidJobPayloadException;
import com.example.minijobrunner.core.JobNotFoundException;
import com.example.minijobrunner.core.JobSnapshot;
import com.example.minijobrunner.core.JobType;
import com.example.minijobrunner.handler.EmailJobRequest;
import com.example.minijobrunner.handler.ReportJobRequest;
import com.example.minijobrunner.repository.JobRepository;
import com.example.minijobrunner.handler.CallableTaskJobRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {

  private final JobRepository jobRepository;
  private final JsonMapper jsonMapper;

  public UUID createJob(JobType type, JsonNode payload) {

    Object validatedPayload;

    try {
      validatedPayload = switch (type) {
        case REPORT -> jsonMapper.treeToValue(
            payload, ReportJobRequest.class
        );

        case SEND_EMAIL -> jsonMapper.treeToValue(
            payload, EmailJobRequest.class
        );

        case CALL_TASK -> jsonMapper.treeToValue(
            payload, CallableTaskJobRequest.class
        );
      };
    } catch (JacksonException | IllegalArgumentException e) {
      throw new InvalidJobPayloadException(
          "Invalid payload for job type: " + type, e
      );
    }

    UUID jobId = UUID.randomUUID();

    String json = jsonMapper.writeValueAsString(validatedPayload);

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