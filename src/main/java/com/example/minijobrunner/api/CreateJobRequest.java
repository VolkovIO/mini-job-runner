package com.example.minijobrunner.api;

import com.example.minijobrunner.core.JobType;
import tools.jackson.databind.JsonNode;

public record CreateJobRequest(
    JobType type,
    JsonNode payload
) {

  public CreateJobRequest {
    if (type == null) {
      throw new IllegalArgumentException(
          "JobType must not be null"
      );
    }

    if (payload == null || !payload.isObject()) {
      throw new IllegalArgumentException(
          "Payload must be a JSON object"
      );
    }
  }
}