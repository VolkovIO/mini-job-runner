package com.example.minijobrunner.report;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.minijobrunner.handler.ReportJobRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Demonstrates two approaches to testing input validation:
 * <p>
 * 1. A regular test with multiple assertions. 2. A parameterized test with independent
 * invocations.
 * <p>
 * Both approaches intentionally verify the same validation rules for educational purposes.
 * <p>
 * Parameterized tests provide separate results for each input and make it easier to add new test
 * cases.
 */
public class ReportJobRequestTest {

  @Test
  void shouldRejectInvalidRequest() {
    assertThrows(IllegalArgumentException.class, () -> new ReportJobRequest(""));
    assertThrows(IllegalArgumentException.class, () -> new ReportJobRequest("    "));
    assertThrows(IllegalArgumentException.class, () -> new ReportJobRequest(null));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "   ", "\t"})
  void shouldRejectInvalidRequest(String name) {
    assertThrows(IllegalArgumentException.class, () -> new ReportJobRequest(name));
  }

}
