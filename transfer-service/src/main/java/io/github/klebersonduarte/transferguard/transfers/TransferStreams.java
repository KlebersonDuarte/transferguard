package io.github.klebersonduarte.transferguard.transfers;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
class TransferStreams {

  private static final Logger LOG = LoggerFactory.getLogger(TransferStreams.class);
  private static final Duration LIFETIME = Duration.ofSeconds(60);
  private static final Duration IDLE_CHECK = Duration.ofSeconds(10);

  private final TransferRepository transfers;
  private final Set<Reader> readers = ConcurrentHashMap.newKeySet();
  private volatile boolean closing;

  TransferStreams(TransferRepository transfers) {
    this.transfers = transfers;
  }

  private record Reader(UUID transferId, Semaphore changes) {}

  SseEmitter open(UUID transferId, int lastStep) {
    var emitter = new SseEmitter(LIFETIME.plus(IDLE_CHECK).toMillis());
    var reader = new Reader(transferId, new Semaphore(0));
    readers.add(reader);
    Thread.ofVirtual().name("transfer-stream").start(() -> stream(reader, emitter, lastStep));
    return emitter;
  }

  @TransactionalEventListener
  void wakeReaders(TransferChanged change) {
    readers.stream()
        .filter(reader -> reader.transferId().equals(change.id()))
        .forEach(reader -> reader.changes().release());
  }

  @EventListener(ContextClosedEvent.class)
  void close() {
    closing = true;
    readers.forEach(reader -> reader.changes().release());
  }

  private void stream(Reader reader, SseEmitter emitter, int lastStep) {
    Instant end = Instant.now().plus(LIFETIME);
    int sent = lastStep;
    try {
      while (!closing && Instant.now().isBefore(end)) {
        List<TransferStep> steps = transfers.history(reader.transferId());
        if (steps.size() <= sent) {
          emitter.send(SseEmitter.event().comment("waiting"));
        }
        for (; sent < steps.size(); sent++) {
          emitter.send(
              SseEmitter.event().id(String.valueOf(sent + 1)).name("step").data(steps.get(sent)));
        }
        if (steps.getLast().toStatus().isFinal()) {
          break;
        }
        reader.changes().tryAcquire(IDLE_CHECK.toMillis(), TimeUnit.MILLISECONDS);
        reader.changes().drainPermits();
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (IOException | IllegalStateException | DataAccessException failure) {
      LOG.debug("Stream of transfer {} ended early", reader.transferId(), failure);
    } finally {
      readers.remove(reader);
      emitter.complete();
    }
  }
}
