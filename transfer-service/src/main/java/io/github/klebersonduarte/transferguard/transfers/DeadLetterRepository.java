package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.Topics;
import io.github.klebersonduarte.transferguard.common.web.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DeadLetterRepository {

  private static final int MAX_KEY_LENGTH = 100;

  private static final String SELECT =
      """
      SELECT id, original_topic AS topic, left(message_key, :maxKey) AS key, error_type,
          received_at, status, replayed_at, replayed_by,
          (status = 'OPEN' AND payload IS NOT NULL AND original_topic IN (:topics)
              AND coalesce(length(message_key), 0) BETWEEN 1 AND :maxKey) AS replayable
      FROM dead_letters
      """;

  private static final String STATUS_FILTER =
      " WHERE (:status::varchar IS NULL OR status = :status)";

  private final JdbcClient jdbc;

  DeadLetterRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  PageResponse<DeadLetter> find(DeadLetterStatus status, int page, int size) {
    String statusName = status == null ? null : status.name();
    List<DeadLetter> letters =
        select(STATUS_FILTER + " ORDER BY received_at DESC, id LIMIT :size OFFSET :offset")
            .param("status", statusName)
            .param("size", size)
            .param("offset", (long) page * size)
            .query(DeadLetter.class)
            .list();
    return PageResponse.of(letters, page, size, count(status));
  }

  long count(DeadLetterStatus status) {
    return jdbc.sql("SELECT count(*) FROM dead_letters" + STATUS_FILTER)
        .param("status", status == null ? null : status.name())
        .query(Long.class)
        .single();
  }

  Optional<DeadLetter> lock(UUID id) {
    return select(" WHERE id = :id FOR UPDATE").param("id", id).query(DeadLetter.class).optional();
  }

  byte[] payload(UUID id) {
    return jdbc.sql("SELECT payload FROM dead_letters WHERE id = :id")
        .param("id", id)
        .query(byte[].class)
        .single();
  }

  void markReplayed(UUID id, String operator) {
    jdbc.sql(
            """
            UPDATE dead_letters
            SET status = 'REPLAYED', replayed_at = now(), replayed_by = :operator
            WHERE id = :id
            """)
        .param("operator", operator)
        .param("id", id)
        .update();
  }

  private JdbcClient.StatementSpec select(String condition) {
    return jdbc.sql(SELECT + condition).param("maxKey", MAX_KEY_LENGTH).param("topics", Topics.ALL);
  }
}
