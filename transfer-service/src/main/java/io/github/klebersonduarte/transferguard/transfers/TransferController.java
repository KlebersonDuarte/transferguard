package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.security.CurrentUser;
import io.github.klebersonduarte.transferguard.common.web.ApiException;
import io.github.klebersonduarte.transferguard.common.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/transfers")
class TransferController {

  private final TransferService service;
  private final TransferRepository transfers;
  private final TransferStreams streams;

  TransferController(
      TransferService service, TransferRepository transfers, TransferStreams streams) {
    this.service = service;
    this.transfers = transfers;
    this.streams = streams;
  }

  @PostMapping
  ResponseEntity<TransferResponse> submit(
      @CurrentUser String customerId,
      @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
      @RequestBody @Valid TransferRequest request) {
    if (request.isToSameAccount()) {
      throw new ApiException(
          HttpStatus.UNPROCESSABLE_CONTENT,
          "SAME_ACCOUNT",
          "Source and destination must be different accounts.");
    }
    var submission =
        service.submit(
            new TransferOrder(
                customerId,
                idempotencyKey,
                request.sourceAccountNumber(),
                request.destinationAccountNumber(),
                request.amountCents()));
    return ResponseEntity.status(submission.isNew() ? HttpStatus.ACCEPTED : HttpStatus.OK)
        .location(URI.create("/api/v1/transfers/" + submission.transfer().id()))
        .body(TransferResponse.from(submission.transfer()));
  }

  @GetMapping
  PageResponse<TransferResponse> list(
      @CurrentUser String customerId,
      @RequestParam(required = false) TransferStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return transfers.findByCustomer(customerId, status, page, size).map(TransferResponse::from);
  }

  @GetMapping("/{id}")
  TransferResponse get(@CurrentUser String customerId, @PathVariable UUID id) {
    return TransferResponse.from(findOwned(id, customerId));
  }

  @GetMapping("/{id}/history")
  List<TransferStep> history(@CurrentUser String customerId, @PathVariable UUID id) {
    return transfers.history(findOwned(id, customerId).id());
  }

  @GetMapping(path = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter stream(
      @CurrentUser String customerId,
      @PathVariable UUID id,
      @RequestHeader(name = "Last-Event-ID", defaultValue = "0") @Min(0) int lastStep) {
    return streams.open(findOwned(id, customerId).id(), lastStep);
  }

  private Transfer findOwned(UUID id, String customerId) {
    return transfers
        .findByIdAndCustomer(id, customerId)
        .orElseThrow(() -> ApiException.notFound("Transfer not found"));
  }
}
