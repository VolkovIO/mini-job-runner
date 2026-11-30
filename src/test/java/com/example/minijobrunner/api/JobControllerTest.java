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
 * Интеграционные тесты REST API с использованием Spring MockMvc.
 *
 * <h2>1. Назначение MockMvc</h2>
 * <p>
 * MockMvc — инструмент Spring Test для тестирования MVC-приложений без запуска настоящего
 * HTTP-сервера и сетевого соединения.
 * <p>
 * Вместо реальных сетевых запросов используются объекты MockHttpServletRequest и
 * MockHttpServletResponse.
 * <p>
 * При этом запрос проходит через настоящую инфраструктуру Spring MVC: DispatcherServlet,
 * маршрутизацию, преобразование аргументов, десериализацию JSON, контроллер и сериализацию ответа.
 *
 * <h2>2. Используемые аннотации</h2>
 *
 * @SpringBootTest: Загружает Spring ApplicationContext с конфигурацией приложения. По умолчанию
 * используется WebEnvironment.MOCK, поэтому встроенный HTTP-сервер не запускается.
 * @AutoConfigureMockMvc: Автоматически создаёт и настраивает объект MockMvc на основе загруженного
 * Spring-контекста.
 * @Autowired: Позволяет получить настроенный экземпляр MockMvc из контекста.
 * @Test: Обозначает тестовый метод JUnit Jupiter.
 *
 * <h2>3. Отличие от WebMvcTest</h2>
 * @WebMvcTest загружает ограниченную часть Spring-контекста, относящуюся преимущественно к
 * MVC-слою. Зависимости контроллера обычно заменяются mock-объектами с помощью @MockitoBean либо
 * подключаются явно.
 * @SpringBootTest совместно с @AutoConfigureMockMvc позволяет проверить взаимодействие реальных
 * компонентов.
 * <p>
 * В данном проекте используются настоящие JobController, MiniJobRunner, ExecutorService и
 * ReportJobHandler. Mockito для их подмены не применяется.
 *
 * <h2>4. Формирование HTTP-запроса</h2>
 * <p>
 * get("/jobs/{id}", id) — создаёт GET-запрос. post("/jobs") — создаёт POST-запрос.
 * put("/resource/{id}", id) — создаёт PUT-запрос. delete("/resource/{id}", id) — создаёт
 * DELETE-запрос.
 * <p>
 * contentType() — определяет формат тела запроса. accept() — определяет ожидаемый формат ответа.
 * content() — устанавливает тело запроса. header() — добавляет HTTP-заголовок. param() — добавляет
 * параметр запроса.
 * <p>
 * mockMvc.perform() — выполняет сформированный запрос через инфраструктуру Spring MVC.
 *
 * <h2>5. Проверка HTTP-ответа</h2>
 * <p>
 * andExpect() — проверяет ожидаемое свойство ответа.
 * <p>
 * status().isOk() — HTTP 200. status().isCreated() — HTTP 201. status().isAccepted() — HTTP 202.
 * status().isNoContent() — HTTP 204. status().isBadRequest() — HTTP 400. status().isNotFound() —
 * HTTP 404. status().isConflict() — HTTP 409. status().isInternalServerError() — HTTP 500.
 * <p>
 * jsonPath("$.id").value(id) — проверяет значение поля JSON. jsonPath("$.id").isNotEmpty() —
 * проверяет непустое значение. jsonPath("$.items[0].name") — обращается к элементу массива.
 * <p>
 * content().string() — проверяет текст тела ответа. content().json() — сравнивает JSON-ответ.
 * header().string() — проверяет значение HTTP-заголовка.
 * <p>
 * andReturn() — возвращает объект MvcResult для дальнейшего анализа выполненного запроса и
 * полученного ответа.
 * <p>
 * andDo(print()) — выводит подробную информацию о запросе, контроллере, исключениях и HTTP-ответе.
 *
 * <h2>6. Асинхронное выполнение заданий</h2>
 * <p>
 * HTTP 202 Accepted означает, что запрос принят для обработки, но не гарантирует успешное
 * завершение задания.
 * <p>
 * MiniJobRunner выполняет задания в отдельном рабочем потоке. Поэтому после POST-запроса задание
 * может находиться в состоянии PENDING, RUNNING, SUCCEEDED или FAILED.
 * <p>
 * Для ожидания успешного завершения используется Awaitility. Библиотека периодически повторяет
 * проверки до выполнения заданного условия или истечения максимального времени.
 * <p>
 * Thread.sleep() для ожидания результата в тестах не используется.
 * <p>
 * Асинхронность фонового задания не следует путать с асинхронной обработкой HTTP-запросов в Spring
 * MVC.
 *
 * <h2>7. Проверка исключений</h2>
 * <p>
 * В unit-тестах проверяется тип Java-исключения через assertThrows.
 * <p>
 * В REST-тестах прежде всего проверяется публичный HTTP-контракт: код ответа, заголовки и тело
 * ответа.
 * <p>
 * Если контроллер перехватывает исключение самостоятельно, MockMvc получает сформированный
 * контроллером HTTP-ответ.
 *
 * <h2>8. Жизненный цикл и изоляция тестов</h2>
 * <p>
 * Spring самостоятельно создаёт и уничтожает управляемые bean. Spring TestContext может повторно
 * использовать контекст между тестами с одинаковой конфигурацией.
 * <p>
 * Нельзя вручную закрывать общий экземпляр MiniJobRunner, полученный из Spring-контекста.
 * <p>
 * Тесты не должны зависеть от порядка своего выполнения. Каждый тест должен самостоятельно
 * подготавливать нужные данные.
 *
 * <h2>9. Отличие от Testcontainers</h2>
 * <p>
 * MockMvc предназначен для тестирования MVC-слоя приложения. Testcontainers предназначен для
 * запуска настоящих внешних зависимостей, например PostgreSQL или Kafka.
 * <p>
 * Эти инструменты могут использоваться совместно: MockMvc выполняет запрос к приложению, а
 * приложение работает с настоящей базой данных в Docker-контейнере.
 *
 * <h2>10. Ограничения</h2>
 * <p>
 * MockMvc не проверяет сетевой транспорт, TLS, реальные особенности работы HTTP-сервера и
 * прокси-сервера.
 * <p>
 * Для полноценных сетевых интеграционных тестов используется SpringBootTest с
 * WebEnvironment.RANDOM_PORT и настоящий HTTP-клиент.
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