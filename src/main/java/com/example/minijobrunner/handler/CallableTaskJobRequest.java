package com.example.minijobrunner.handler;

public record CallableTaskJobRequest(
    Operation operation,
    String text
) {

  public enum Operation {
    UPPERCASE,
    REVERSE
  }

  public CallableTaskJobRequest {
    if (operation == null || text == null) {
      throw new IllegalArgumentException(
          "Operation and text must not be null"
      );
    }
  }
}