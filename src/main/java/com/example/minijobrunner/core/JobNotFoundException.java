package com.example.minijobrunner.core;

import java.util.UUID;

public class JobNotFoundException extends IllegalArgumentException {

  public JobNotFoundException(UUID jobId) {
    super("Unknown job: " + jobId);
  }
}