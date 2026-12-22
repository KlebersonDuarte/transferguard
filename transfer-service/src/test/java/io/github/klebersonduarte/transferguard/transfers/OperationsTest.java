package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_COMMANDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReserved;
import io.github.klebersonduarte.transferguard.contracts.v1.Metadata;
import io.github.klebersonduarte.transferguard.testsupport.Concurrently;
import io.github.klebersonduarte.transferguard.testsupport.TopicReader;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

class OperationsTest extends IntegrationTest {

  private static final byte[] GARBAGE = "garbage".getBytes();

  @Autowired JdbcClient jdbc;
  @Autowired TopicReader topics;

  private final String key = UUID.randomUUID().toString();

  private ResultActions getOperations(String path) throws Exception {
    return mvc.perform(
        get("/api/v1/operations" + path)
            .header(HttpHeaders.AUTHORIZATION, tokens.operator("olivia")));
  }

  private ResultActions replay(UUID id) throws Exception {
    return mvc.perform(
        post("/api/v1/operations/dead-letters/" + id + "/replay")
            .header(HttpHeaders.AUTHORIZATION, tokens.operator("olivia")));
  }

  private UUID store(String topic, String messageKey, byte[] payload) {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO dead_letters (id, original_topic, original_partition, original_offset,
                message_key, payload, error_type)
            VALUES (?, ?, 0, ?, ?, ?, 'InvalidMessageException')
            """)
        .params(id, topic, System.nanoTime(), messageKey, payload)
        .update();
    return id;
  }

  private long openLettersOfKey() {
    return jdbc.sql("SELECT count(*) FROM dead_letters WHERE message_key = ? AND status = 'OPEN'")
        .param(key)
        .query(Long.class)
        .single();
  }

  @Test
  void listsFailedMessagesWithoutTheirContent() throws Exception {
    UUID id = store(RISK_COMMANDS, key, GARBAGE);

    getOperations("/dead-letters?status=OPEN&size=1")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].id").value(id.toString()))
        .andExpect(jsonPath("$.content[0].topic").value(RISK_COMMANDS))
        .andExpect(jsonPath("$.content[0].key").value(key))
        .andExpect(jsonPath("$.content[0].errorType").value("InvalidMessageException"))
        .andExpect(jsonPath("$.content[0].receivedAt").isNotEmpty())
        .andExpect(jsonPath("$.content[0].replayable").value(true))
        .andExpect(jsonPath("$.content[0].payload").doesNotExist());
    getOperations("/dead-letters?status=REPLAYED&size=100")
        .andExpect(jsonPath("$.content[*].id", not(hasItem(id.toString()))));
  }

  @Test
  void replayRecordsTheOperatorAndHappensOnce() throws Exception {
    UUID id = store(RISK_COMMANDS, key, GARBAGE);

    replay(id)
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("REPLAYED"))
        .andExpect(jsonPath("$.replayedBy").value("olivia"))
        .andExpect(jsonPath("$.replayedAt").isNotEmpty());
    replay(id)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ALREADY_REPLAYED"));

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(topics.read(RISK_COMMANDS, key)).containsExactly(GARBAGE));
  }

  @Test
  void simultaneousReplaysSendOneMessage() throws Exception {
    UUID id = store(RISK_COMMANDS, key, GARBAGE);

    List<Integer> statuses =
        Concurrently.run(10, i -> () -> replay(id).andReturn().getResponse().getStatus());

    assertThat(statuses).containsOnlyOnce(202).containsOnly(202, 409);
    assertThat(
            jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = ?")
                .param(key)
                .query(Long.class)
                .single())
        .isOne();
  }

  @Test
  void replayedEventCompletesTheStepItMissed() throws Exception {
    UUID transferId = newTransfer();
    byte[] reserved =
        AccountsEvent.newBuilder()
            .setMetadata(
                Metadata.newBuilder()
                    .setMessageId(UUID.randomUUID().toString())
                    .setTransferId(transferId.toString()))
            .setFundsReserved(FundsReserved.getDefaultInstance())
            .build()
            .toByteArray();

    replay(store(ACCOUNTS_EVENTS, transferId.toString(), reserved))
        .andExpect(status().isAccepted());

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            getAs(customer, "/" + transferId)
                .andExpect(jsonPath("$.status").value("PENDING_RISK")));
  }

  @Test
  void messageThatFailsAgainIsStoredAgain() throws Exception {
    replay(store(ACCOUNTS_EVENTS, key, GARBAGE)).andExpect(status().isAccepted());

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(openLettersOfKey()).isOne());
  }

  @Test
  void incompleteMessagesCannotBeReplayed() throws Exception {
    for (UUID id :
        List.of(
            store(RISK_COMMANDS, key, null),
            store(RISK_COMMANDS, null, GARBAGE),
            store(RISK_COMMANDS, "k".repeat(101), GARBAGE),
            store("unknown.topic", key, GARBAGE))) {
      replay(id)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NOT_REPLAYABLE"));
    }
    replay(UUID.randomUUID())
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void customersCannotReplay() throws Exception {
    UUID id = store(RISK_COMMANDS, key, GARBAGE);

    mvc.perform(
            post("/api/v1/operations/dead-letters/" + id + "/replay")
                .header(HttpHeaders.AUTHORIZATION, tokens.customer(customer)))
        .andExpect(status().isForbidden());
    assertThat(openLettersOfKey()).isOne();
  }

  @Test
  void listsTransfersThatKeepRetrying() throws Exception {
    UUID stuck = settlingAfter(3);
    UUID retrying = settlingAfter(2);

    getOperations("/transfers?size=100")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].id", hasItem(stuck.toString())))
        .andExpect(jsonPath("$.content[*].id", not(hasItem(retrying.toString()))))
        .andExpect(jsonPath("$.content[*].attempts", hasItem(3)))
        .andExpect(jsonPath("$.content[0].customerId").doesNotExist());
  }

  private UUID settlingAfter(int attempts) throws Exception {
    UUID id = newTransfer();
    jdbc.sql(
            """
            UPDATE transfers SET status = 'SETTLING', attempts = ?, due_at = now() + interval '1h'
            WHERE id = ?
            """)
        .params(attempts, id)
        .update();
    return id;
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/dead-letters?status=UNKNOWN",
        "/dead-letters?size=101",
        "/dead-letters?page=-1",
        "/transfers?size=0"
      })
  void refusesInvalidQueries(String path) throws Exception {
    getOperations(path)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }
}
