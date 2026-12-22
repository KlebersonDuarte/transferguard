package io.github.klebersonduarte.transferguard.common.messaging;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class MessageTracing {

  private static final String TRACE_PARENT = "traceparent";

  private final Tracer tracer;
  private final Propagator propagator;

  MessageTracing(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
    this.tracer = tracer.getIfAvailable(() -> Tracer.NOOP);
    this.propagator = propagator.getIfAvailable(() -> Propagator.NOOP);
  }

  String currentTraceParent() {
    TraceContext context = tracer.currentTraceContext().context();
    if (context == null) {
      return null;
    }
    Map<String, String> fields = new HashMap<>();
    propagator.inject(context, fields, Map::put);
    return fields.get(TRACE_PARENT);
  }

  Span startSend(ProducerRecord<String, byte[]> message, String traceParent, Instant savedAt) {
    Span span =
        propagator
            .extract(message, (ignored, field) -> TRACE_PARENT.equals(field) ? traceParent : null)
            .kind(Span.Kind.PRODUCER)
            .name("outbox " + message.topic())
            .tag("messaging.system", "kafka")
            .tag("messaging.destination.name", message.topic())
            .tag("transfer.id", message.key())
            .startTimestamp(savedAt.toEpochMilli(), TimeUnit.MILLISECONDS)
            .start();
    propagator.inject(
        span.context(),
        message,
        (target, field, value) -> target.headers().add(field, value.getBytes(UTF_8)));
    return span;
  }
}
