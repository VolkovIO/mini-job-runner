package com.example.minijobrunner.handler;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class EmailJobHandler {

  public String handle(EmailJobRequest request) {

    log.info(
        "Simulated email sent: to={}, subject={}, body={}",
        request.to(),
        request.subject(),
        request.body()
    );

    return "Email simulated for " + request.to();
  }
}