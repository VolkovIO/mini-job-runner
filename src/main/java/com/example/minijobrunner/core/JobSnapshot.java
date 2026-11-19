package com.example.minijobrunner.core;

import java.util.UUID;

/**
 * A consistent view of one job's state and outcome.
 */
public record JobSnapshot(
    UUID id,
    JobStatus status,
    String result,
    String error
) {

}