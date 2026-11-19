package com.example.minijobrunner.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.example.minijobrunner.core.JobStatus;
import com.example.minijobrunner.core.MiniJobRunner;
import java.util.UUID;
import org.junit.jupiter.api.Test;

public class ReportJobHandlerTest {

  private final ReportJobHandler reportJobHandler = new ReportJobHandler();

  @Test
  void shouldGenerateReportForValidRequest() {
    var request = new ReportRequest("Good request");
    assertEquals("Report generated: Good request", reportJobHandler.handle(request));
  }

  @Test
  void shouldExecuteReportRequest() {
    var request = new ReportRequest("sales");
    var runner = new MiniJobRunner();
    UUID jobId;

    // Closing the runner waits for the job before we check its final status.
    try (runner) {
      jobId = runner.enqueue(() -> reportJobHandler.handle(request));
    }

    var job = runner.getJob(jobId);
    // The snapshot contains the successful result and no error.
    assertEquals(JobStatus.SUCCEEDED, job.status());
    assertEquals("Report generated: sales", job.result());
    assertNull(job.error());
  }

}
