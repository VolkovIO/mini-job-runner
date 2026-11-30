package com.example.minijobrunner.core;

public class InvalidJobPayloadException extends IllegalArgumentException {

  public InvalidJobPayloadException(String message, Throwable cause) {
    super(message, cause);
  }
}