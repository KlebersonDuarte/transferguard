package io.github.klebersonduarte.transferguard.common.messaging;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Inbox {

  private final JdbcClient jdbc;

  public Inbox(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean isNew(UUID messageId) {
    return jdbc.sql(
                "INSERT INTO processed_messages (message_id) VALUES (:id) ON CONFLICT DO NOTHING")
            .param("id", messageId)
            .update()
        == 1;
  }
}
