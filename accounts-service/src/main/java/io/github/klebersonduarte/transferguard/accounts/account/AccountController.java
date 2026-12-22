package io.github.klebersonduarte.transferguard.accounts.account;

import io.github.klebersonduarte.transferguard.accounts.web.NotFoundException;
import io.github.klebersonduarte.transferguard.accounts.web.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The customer header is temporary: the access token replaces it when login is added. */
@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

  private static final String CUSTOMER_HEADER = "X-Customer-Id";
  private static final String ACCOUNT_NUMBER = "[0-9]{1,20}";

  private final AccountRepository accounts;
  private final StatementRepository statements;

  AccountController(AccountRepository accounts, StatementRepository statements) {
    this.accounts = accounts;
    this.statements = statements;
  }

  @GetMapping
  List<AccountResponse> list(
      @RequestHeader(CUSTOMER_HEADER) @NotBlank @Size(max = 100) String customerId) {
    return accounts.findByOwner(customerId).stream().map(AccountResponse::from).toList();
  }

  @GetMapping("/{number}")
  AccountResponse get(
      @RequestHeader(CUSTOMER_HEADER) @NotBlank @Size(max = 100) String customerId,
      @PathVariable @Pattern(regexp = ACCOUNT_NUMBER) String number) {
    return AccountResponse.from(findOwned(number, customerId));
  }

  @GetMapping("/{number}/entries")
  PageResponse<EntryResponse> entries(
      @RequestHeader(CUSTOMER_HEADER) @NotBlank @Size(max = 100) String customerId,
      @PathVariable @Pattern(regexp = ACCOUNT_NUMBER) String number,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return statements.find(findOwned(number, customerId).id(), page, size);
  }

  private Account findOwned(String number, String customerId) {
    return accounts
        .findByNumberAndOwner(number, customerId)
        .orElseThrow(() -> new NotFoundException("Account not found"));
  }
}
