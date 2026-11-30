package com.example.minijobrunner.api;

import com.example.minijobrunner.core.InvalidJobPayloadException;
import com.example.minijobrunner.core.JobNotFoundException;
import com.example.minijobrunner.core.JobSnapshot;
import com.example.minijobrunner.service.JobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Jobs", description = "Background job management")
@RestController
@RequestMapping("/jobs")
@RequiredArgsConstructor
public class JobController {

  private final JobService jobService;

  @Operation(summary = "Submit a new background job")
  @ApiResponse(responseCode = "202", description = "Job accepted")
  @ApiResponse(responseCode = "400", description = "Invalid job request")
  @PostMapping
  @RequestBody(
      content = @Content(
          mediaType = MediaType.APPLICATION_JSON_VALUE,
          examples = {
              @ExampleObject(
                  name = "REPORT",
                  summary = "Отчёт о продажах",
                  value = """
                      {
                        "type": "REPORT",
                        "payload": {
                          "name": "sales"
                        }
                      }
                      """
              ),
              @ExampleObject(
                  name = "SEND_EMAIL",
                  summary = "Отправка письма",
                  value = """
                      {
                        "type": "SEND_EMAIL",
                        "payload": {
                          "to": "user@example.com",
                          "subject": "Report",
                          "body": "Report is ready"
                        }
                      }
                      """
              ),
              @ExampleObject(
                  name = "CALL_TASK",
                  summary = "Callable task (UPPERCASE/REVERSE)",
                  value = """
                      {
                        "type": "CALL_TASK",
                        "payload": {
                          "operation": "UPPERCASE",
                          "text": "hello world"
                        }
                      }
                      """
              )
          }
      )
  )
  public ResponseEntity<JobCreatedResponse> createJob(
      @org.springframework.web.bind.annotation.RequestBody CreateJobRequest request) {

    try {
      UUID jobId = jobService.createJob(
          request.type(),
          request.payload()
      );

      return ResponseEntity.accepted()
          .body(new JobCreatedResponse(jobId));

    } catch (InvalidJobPayloadException e) {
      return ResponseEntity.badRequest().build();
    }
  }

  @Operation(summary = "Get job status and result")
  @GetMapping("/{id}")
  public ResponseEntity<JobSnapshot> getJob(
      @org.springframework.web.bind.annotation.PathVariable("id") UUID id) {
    try {
      return ResponseEntity.ok(jobService.getJob(id));
    } catch (JobNotFoundException e) {
      return ResponseEntity.notFound().build();
    }
  }

}