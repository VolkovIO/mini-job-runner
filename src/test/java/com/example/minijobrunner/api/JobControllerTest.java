package com.example.minijobrunner.api;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Integration tests for the persistent job API using the real Spring application.
 *
 * <h2>1. What MockMvc exercises</h2>
 * <p>MockMvc sends mock HTTP requests through Spring MVC without opening a network
 * port. The DispatcherServlet, routing, argument conversion, JSON deserialization, controller, and
 * response serialization are real. MockMvc does not check TCP, TLS, an actual embedded server, or
 * reverse-proxy behavior.
 *
 * <h2>2. Application components used by this test</h2>
 * <p>{@code @SpringBootTest} loads the application context. Its default MOCK web
 * environment does not start an HTTP server. {@code @AutoConfigureMockMvc} creates the MockMvc
 * instance, and {@code @ActiveProfiles("test")} selects the separate local PostgreSQL database
 * configured in application-test.yml.
 *
 * <p>The controller, service, repository, scheduler, JobPoller, JobWorker, worker
 * executor, and handlers are real. These dependencies are not replaced with Mockito mocks. The
 * database and its schema must already exist before the test starts. A controller-only slice such
 * as {@code @WebMvcTest} would exercise a different boundary and normally replace service
 * dependencies with mocks.
 *
 * <h2>3. The successful submission scenario</h2>
 * <ol>
 *   <li>POST a valid job type and its JSON payload to /jobs.</li>
 *   <li>Assert HTTP 202 and read the generated jobId from the response.</li>
 *   <li>Save that UUID so cleanup only affects this test's own job.</li>
 *   <li>Repeatedly GET the job until its persisted state is SUCCEEDED.</li>
 *   <li>Check both the UUID and the expected handler result.</li>
 * </ol>
 *
 * <p>The parameterized method runs this scenario for REPORT, SEND_EMAIL, and
 * CALL_TASK. HTTP 202 confirms acceptance and persistence; it does not mean that
 * the handler has already completed successfully.
 *
 * <h2>4. Why Awaitility is needed</h2>
 * <p>JobPoller submits work to a separate pool, and JobWorker performs the database
 * claim and handler execution on a worker thread. A response can therefore be read
 * before the job has finished. Awaitility retries the assertions for up to fifteen
 * seconds instead of assuming completion or sleeping for an arbitrary fixed delay.
 * This background execution is separate from asynchronous HTTP handling in MVC.
 *
 * <h2>5. Reading the request and assertion code</h2>
 * <p>{@code mockMvc.perform(...)} executes a request. {@code contentType(...)}
 * identifies the request-body format, and {@code content(...)} provides JSON.
 * {@code andExpect(...)} checks the response status or a JSONPath value.
 * {@code andReturn()} exposes the response so JsonPath can extract jobId.
 * {@code andDo(print())} prints request and response diagnostics for inspection.
 *
 * <h2>6. Error scenarios</h2>
 * <p>Separate tests check HTTP 404 for an unknown UUID, HTTP 400 for malformed UUIDs,
 * and HTTP 400 for invalid type or payload data. These assertions check the public
 * HTTP contract rather than a particular Java exception escaping the controller.
 *
 * <h2>7. Database visibility and cleanup</h2>
 * <p>This test is not wrapped in a test-managed transaction. The background worker
 * uses another thread and connection, so it could not see an uncommitted INSERT
 * made inside such a transaction. The real application SQL operations commit
 * independently, and cleanup is explicit.
 *
 * <p>After each scenario, cleanup deletes only the captured UUID and only if its
 * status is not RUNNING. It must not delete a row while a handler is still using
 * it. A timeout can therefore leave a running row behind; an INSERT whose UUID
 * was never captured can also remain. Inspect the disposable test database after
 * failures, and do not point an unrelated running application at that database.
 *
 * <h2>8. Spring lifecycle and limits</h2>
 * <p>Spring Test manages and can cache the context. Tests must not manually shut
 * down the shared worker executor. Each scenario creates its own data and does
 * not rely on the order in which the test methods run.
 *
 * <p>These tests verify API integration and observable job results. They do not
 * prove that four real handlers overlap, validate every shutdown path, or establish
 * crash recovery and exactly-once external side effects. Focused concurrency tests
 * exercise SQL claiming and the poller/executor contract separately.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JobControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  private UUID createdJobId;

  @AfterEach
  void cleanUp() {
    if (createdJobId != null) {
      jdbcTemplate.update("""
          DELETE FROM jobs
          WHERE id = ?
            AND status <> 'RUNNING'
          """, createdJobId);
    }
  }

  static Stream<Arguments> validJobs() {
    return Stream.of(
        Arguments.of("""
            {
              "type": "REPORT",
              "payload": {
                "name": "sales"
              }
            }
            """, "Report generated: sales"),

        Arguments.of("""
            {
              "type": "SEND_EMAIL",
              "payload": {
                "to": "user@example.com",
                "subject": "Report",
                "body": "Report is ready"
              }
            }
            """, "Email simulated for user@example.com"),

        Arguments.of("""
            {
              "type": "CALL_TASK",
              "payload": {
                "operation": "UPPERCASE",
                "text": "hello world"
              }
            }
            """, "HELLO WORLD")
    );
  }

  @ParameterizedTest
  @MethodSource("validJobs")
  void shouldSubmitAndCompleteJob(
      String json, String expectedResult) throws Exception {

    var response = mockMvc.perform(post("/jobs")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.jobId").isNotEmpty())
        .andReturn();

    String jobId = JsonPath.read(
        response.getResponse().getContentAsString(),
        "$.jobId"
    );

    createdJobId = UUID.fromString(jobId);

    await()
        .atMost(Duration.ofSeconds(15))
        .untilAsserted(() ->
            mockMvc.perform(get("/jobs/{id}", jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.result").value(expectedResult))
        );
  }

  @Test
  void shouldReturnNotFoundForUnknownJob() throws Exception {
    UUID jobId = UUID.randomUUID();

    mockMvc.perform(get("/jobs/{id}", jobId))
        .andDo(print())
        .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(strings = {
      """
          {
            "type": "REPORT",
            "payload": {"name": ""}
          }
          """,
      """
          {
            "type": "UNKNOWN",
            "payload": {"name": "sales"}
          }
          """,
      """
          {
            "type": "REPORT"
          }
          """,
      """
          {
            "type": "SEND_EMAIL",
            "payload": {"name": "sales"}
          }
          """
  })
  void shouldRejectInvalidJobRequest(String json) throws Exception {
    mockMvc.perform(post("/jobs")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json))
        .andExpect(status().isBadRequest());
  }

  @Test
  void shouldRejectInvalidJobId() throws Exception {
    mockMvc.perform(get("/jobs/invalid-uuid"))
        .andExpect(status().isBadRequest());
  }

}