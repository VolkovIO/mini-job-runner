package com.example.minijobrunner.report;

public class ReportJobHandler {

  public String handle(ReportRequest request) {
    return "Report generated: " + request.name();
  }
}