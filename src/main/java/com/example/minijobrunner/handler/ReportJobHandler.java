package com.example.minijobrunner.handler;

public class ReportJobHandler {

  public String handle(ReportJobRequest request) throws InterruptedException {
    Thread.sleep(5000);
    return "Report generated: " + request.name();
  }
}