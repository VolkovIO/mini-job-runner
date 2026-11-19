package com.example.minijobrunner.report;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

public class ReportRequestTest {

  @Test
  void shouldRejectInvalidRequest() {
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest(""));
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest("    "));
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest(null));
  }

}
