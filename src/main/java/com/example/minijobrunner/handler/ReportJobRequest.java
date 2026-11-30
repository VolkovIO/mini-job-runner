package com.example.minijobrunner.handler;

public record ReportJobRequest(String name) {

  public ReportJobRequest {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("Report name must not be null or blank");
    }
  }
}