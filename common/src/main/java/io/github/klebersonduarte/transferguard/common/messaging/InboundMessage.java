package io.github.klebersonduarte.transferguard.common.messaging;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Parser;
import io.github.klebersonduarte.transferguard.contracts.v1.Metadata;
import java.util.UUID;
import java.util.function.Function;

public record InboundMessage<T>(UUID id, UUID transferId, T body) {

  public static <T> InboundMessage<T> parse(
      byte[] payload, Parser<T> parser, Function<T, Metadata> metadataOf) {
    try {
      T body = parser.parseFrom(payload);
      Metadata metadata = metadataOf.apply(body);
      return new InboundMessage<>(
          UUID.fromString(metadata.getMessageId()),
          UUID.fromString(metadata.getTransferId()),
          body);
    } catch (InvalidProtocolBufferException | IllegalArgumentException e) {
      throw new InvalidMessageException("Unreadable message", e);
    }
  }
}
