package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_EVENTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand.CommandCase;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReserved;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsSettled;
import io.github.klebersonduarte.transferguard.contracts.v1.Metadata;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskApproved;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import io.github.klebersonduarte.transferguard.testsupport.TopicReader;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;

abstract class FlowTest extends IntegrationTest {

  @Autowired KafkaTemplate<String, byte[]> kafka;
  @Autowired TopicReader topics;
  @Autowired JdbcClient jdbc;

  UUID id;

  @BeforeEach
  void requestTransfer() throws Exception {
    id = newTransfer();
  }

  Metadata.Builder metadata() {
    return Metadata.newBuilder()
        .setMessageId(UUID.randomUUID().toString())
        .setTransferId(id.toString());
  }

  AccountsEvent.Builder accounts() {
    return AccountsEvent.newBuilder().setMetadata(metadata());
  }

  RiskEvent.Builder risk() {
    return RiskEvent.newBuilder().setMetadata(metadata());
  }

  AccountsEvent reserved() {
    return accounts().setFundsReserved(FundsReserved.getDefaultInstance()).build();
  }

  AccountsEvent settled() {
    return accounts().setFundsSettled(FundsSettled.getDefaultInstance()).build();
  }

  RiskEvent approved() {
    return risk().setRiskApproved(RiskApproved.getDefaultInstance()).build();
  }

  void send(AccountsEvent event) {
    kafka.send(ACCOUNTS_EVENTS, id.toString(), event.toByteArray());
  }

  void send(RiskEvent event) {
    kafka.send(RISK_EVENTS, id.toString(), event.toByteArray());
  }

  String currentStatus() throws Exception {
    return JsonPath.read(
        getAs(customer, "/" + id).andReturn().getResponse().getContentAsString(), "$.status");
  }

  void expectStatus(TransferStatus expected) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(currentStatus()).isEqualTo(expected.name()));
  }

  List<String> history(String field) throws Exception {
    return JsonPath.read(
        getAs(customer, "/" + id + "/history").andReturn().getResponse().getContentAsString(),
        "$[*]." + field);
  }

  void awaitProcessed(Metadata metadata) {
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() ->
            jdbc.sql("SELECT count(*) FROM processed_messages WHERE message_id = ?")
                    .param(UUID.fromString(metadata.getMessageId()))
                    .query(Long.class)
                    .single()
                == 1);
  }

  void expectCommands(CommandCase... expected) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            assertThat(topics.read(ACCOUNTS_COMMANDS, id.toString()))
                .extracting(payload -> AccountsCommand.parseFrom(payload).getCommandCase())
                .containsExactly(expected));
  }
}
