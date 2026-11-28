package com.example.minijobrunner.core;

import java.time.Instant;
import java.util.UUID;

public record Job(
    UUID id,
    JobType type,
    String payload,
    JobStatus status,
    String result,
    String error,
    Instant createdAt
) {

}