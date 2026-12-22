package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.security.CurrentUser;
import io.github.klebersonduarte.transferguard.common.web.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/operations")
class OperationsController {

  private final TransferRepository transfers;
  private final DeadLetterRepository letters;
  private final DeadLetterService service;

  OperationsController(
      TransferRepository transfers, DeadLetterRepository letters, DeadLetterService service) {
    this.transfers = transfers;
    this.letters = letters;
    this.service = service;
  }

  @GetMapping("/transfers")
  PageResponse<StuckTransfer> stuckTransfers(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return transfers.findStuck(page, size);
  }

  @GetMapping("/dead-letters")
  PageResponse<DeadLetter> deadLetters(
      @RequestParam(required = false) DeadLetterStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return letters.find(status, page, size);
  }

  @PostMapping("/dead-letters/{id}/replay")
  @ResponseStatus(HttpStatus.ACCEPTED)
  DeadLetter replay(@PathVariable UUID id, @CurrentUser String operator) {
    return service.replay(id, operator);
  }
}
