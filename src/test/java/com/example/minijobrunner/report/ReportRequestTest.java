package com.example.minijobrunner.report;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

public class ReportRequestTest {

  @Test
  void shouldRejectInvalidRequest() {
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest(""));
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest("    "));
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest(null));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "   ", "\t"})
  void shouldRejectInvalidRequest(String name) {
    assertThrows(IllegalArgumentException.class, () -> new ReportRequest(name));
  }

}
