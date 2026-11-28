package com.example.minijobrunner.api;

import com.example.minijobrunner.core.JobType;
import com.example.minijobrunner.report.ReportRequest;

public record CreateJobRequest(
    JobType type,
    ReportRequest payload
) {

  public CreateJobRequest {
    if (type == null) {
      throw new IllegalArgumentException("JobType must not be null");
    }

    if (payload == null) {
      throw new IllegalArgumentException("ReportRequest must not be null");
    }
  }
}