package com.example.minijobrunner.report;

public class ReportJobHandler {

  public String handle(ReportRequest request) throws InterruptedException {
    Thread.sleep(2000);
    return "Report generated: " + request.name();
  }
}