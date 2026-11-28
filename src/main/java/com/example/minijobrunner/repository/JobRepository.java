package com.example.minijobrunner.repository;

import com.example.minijobrunner.core.Job;
import com.example.minijobrunner.core.JobStatus;
import com.example.minijobrunner.core.JobType;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JobRepository {

  private final JdbcTemplate jdbcTemplate;

  private static final RowMapper<Job> JOB_ROW_MAPPER =
      (rs, rowNum) -> new Job(
          rs.getObject("id", UUID.class),
          JobType.valueOf(rs.getString("type")),
          rs.getString("payload"),
          JobStatus.valueOf(rs.getString("status")),
          rs.getString("result"),
          rs.getString("error"),
          rs.getObject("created_at", OffsetDateTime.class).toInstant()
      );

  public void insert(UUID id, JobType type, String payload) {
    String sql = """
        INSERT INTO jobs (id, type, payload)
        VALUES (?, ?, CAST(? AS jsonb))
        """;

    jdbcTemplate.update(sql, id, type.name(), payload);
  }

  public Optional<Job> findById(UUID id) {
    String sql = """
        SELECT id, type, payload, status,
               result, error, created_at
        FROM jobs
        WHERE id = ?
        """;

    return jdbcTemplate.query(sql, JOB_ROW_MAPPER, id)
        .stream()
        .findFirst();
  }

}