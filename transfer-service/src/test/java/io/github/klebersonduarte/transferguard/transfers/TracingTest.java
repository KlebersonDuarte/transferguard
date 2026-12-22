package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_COMMANDS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class TracingTest extends FlowTest {

  private static String newTraceId() {
    return UUID.randomUUID().toString().replace("-", "");
  }

  private static String traceParent(String traceId) {
    return "00-" + traceId + "-00f067aa0ba902b7-01";
  }

  private String traceParentOf(String topic) {
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> topics.read(topic, id.toString()).size() == 1);
    ConsumerRecord<String, byte[]> message = topics.messages(topic, id.toString()).getFirst();
    return new String(message.headers().lastHeader("traceparent").value(), UTF_8);
  }

  @Test
  void commandContinuesTheTraceOfTheRequest() throws Exception {
    String traceId = newTraceId();
    id =
        idOf(
            mvc.perform(
                    post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, tokens.customer(customer))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header("traceparent", traceParent(traceId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(order(15_000)))
                .andReturn());

    assertThat(traceParentOf(ACCOUNTS_COMMANDS)).contains(traceId);
  }

  @Test
  void nextCommandContinuesTheTraceOfTheEvent() {
    String traceId = newTraceId();
    var event = new ProducerRecord<>(ACCOUNTS_EVENTS, id.toString(), reserved().toByteArray());
    event.headers().add("traceparent", traceParent(traceId).getBytes(UTF_8));

    kafka.send(event);

    assertThat(traceParentOf(RISK_COMMANDS)).contains(traceId);
  }
}
