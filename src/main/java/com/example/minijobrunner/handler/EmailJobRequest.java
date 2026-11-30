package com.example.minijobrunner.handler;

public record EmailJobRequest(
    String to,
    String subject,
    String body
) {

  public EmailJobRequest {
    if (to == null || to.isBlank()) {
      throw new IllegalArgumentException(
          "Recipient must not be blank"
      );
    }

    if (subject == null || subject.isBlank()) {
      throw new IllegalArgumentException(
          "Subject must not be blank"
      );
    }

    if (body == null || body.isBlank()) {
      throw new IllegalArgumentException(
          "Email body must not be blank"
      );
    }
  }
}
