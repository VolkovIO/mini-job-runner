package com.example.minijobrunner.report;

public record ReportRequest(String name) {

  public ReportRequest {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("Report name must not be null or blank");
    }
  }
}