package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.Outbox;
import io.github.klebersonduarte.transferguard.common.web.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DeadLetterService {

  private final DeadLetterRepository letters;
  private final Outbox outbox;

  DeadLetterService(DeadLetterRepository letters, Outbox outbox) {
    this.letters = letters;
    this.outbox = outbox;
  }

  @Transactional
  public DeadLetter replay(UUID id, String operator) {
    DeadLetter letter =
        letters.lock(id).orElseThrow(() -> ApiException.notFound("Message not found"));
    if (letter.status() == DeadLetterStatus.REPLAYED) {
      throw new ApiException(
          HttpStatus.CONFLICT, "ALREADY_REPLAYED", "The message was already sent again.");
    }
    if (!letter.replayable()) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "NOT_REPLAYABLE",
          "The message has no content, key or known topic to be sent again.");
    }
    outbox.resend(id, letter.topic(), letter.key(), letters.payload(id));
    letters.markReplayed(id, operator);
    return letters.lock(id).orElseThrow();
  }
}
