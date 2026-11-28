package com.example.minijobrunner.api;

import com.example.minijobrunner.core.MiniJobRunner;
import com.example.minijobrunner.report.ReportJobHandler;
import com.example.minijobrunner.report.ReportRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Jobs", description = "Background job management")
@RestController
@RequestMapping("/jobs")
@RequiredArgsConstructor
public class JobController {

  private final MiniJobRunner runner;
  private final ReportJobHandler reportJobHandler;

  @Operation(summary = "Submit a new report job")
  @ApiResponse(responseCode = "202", description = "Job accepted")
  @PostMapping
  public ResponseEntity<JobCreatedResponse> createJob(@RequestBody ReportRequest request) {
    UUID jobId = runner.enqueue(
        () -> reportJobHandler.handle(request));

    return ResponseEntity.accepted().
        body(new JobCreatedResponse(jobId));
  }

}