package io.github.klebersonduarte.transferguard.accounts.account;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import io.github.klebersonduarte.transferguard.accounts.hold.HoldService;
import io.github.klebersonduarte.transferguard.accounts.hold.ReservationRequest;
import io.github.klebersonduarte.transferguard.testsupport.TokenIssuer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AccountApiTest extends IntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired HoldService holds;
  @Autowired TokenIssuer tokens;

  private final String customer = "customer-" + UUID.randomUUID();

  private ResultActions getAs(String customerId, String path) throws Exception {
    return mvc.perform(
        get("/api/v1/accounts" + path)
            .header(HttpHeaders.AUTHORIZATION, tokens.customer(customerId)));
  }

  private UUID transfer(String source, String destination, long amountCents) {
    UUID transferId = UUID.randomUUID();
    holds.reserve(new ReservationRequest(transferId, customer, source, destination, amountCents));
    holds.settle(transferId);
    return transferId;
  }

  @Test
  void showsBalanceReservedAndAvailableAmounts() throws Exception {
    String number = openAccount(customer, 250_000);
    String destination = openAccount("bruno", 0);
    holds.reserve(new ReservationRequest(UUID.randomUUID(), customer, number, destination, 15_000));

    String expected =
        """
        {"number":"%s","status":"ACTIVE","currency":"BRL","balanceCents":250000,
         "reservedCents":15000,"availableCents":235000}
        """
            .formatted(number);
    getAs(customer, "/" + number)
        .andExpect(status().isOk())
        .andExpect(content().json(expected, JsonCompareMode.STRICT));
  }

  @Test
  void listsOnlyOwnAccounts() throws Exception {
    String first = openAccount(customer, 1);
    openAccount("someone-else", 1);
    String second = openAccount(customer, 1);

    getAs(customer, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].number", contains(first, second)));
  }

  @Test
  void foreignUnknownAndInternalAccountsAreNotFound() throws Exception {
    String foreign = openAccount("someone-else", 1);

    for (String path : new String[] {foreign, "1", "000000", foreign + "/entries"}) {
      getAs(customer, "/" + path)
          .andExpect(status().isNotFound())
          .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
  }

  @Test
  void statementShowsNewestEntriesFirst() throws Exception {
    String number = openAccount(customer, 10_000);
    UUID transferId = transfer(number, openAccount("bruno", 0), 4_000);

    getAs(customer, "/" + number + "/entries")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(jsonPath("$.content[0].transferId").value(transferId.toString()))
        .andExpect(jsonPath("$.content[0].amountCents").value(-4_000))
        .andExpect(jsonPath("$.content[0].balanceAfterCents").value(6_000))
        .andExpect(jsonPath("$.content[0].createdAt").isNotEmpty())
        .andExpect(jsonPath("$.content[1].transferId").value(nullValue()))
        .andExpect(jsonPath("$.content[1].amountCents").value(10_000))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(1));
  }

  @Test
  void statementIsPaginated() throws Exception {
    String number = openAccount(customer, 10_000);
    String destination = openAccount("bruno", 0);
    transfer(number, destination, 1_000);
    transfer(number, destination, 1_000);

    getAs(customer, "/" + number + "/entries?page=1&size=2")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].amountCents").value(10_000))
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.size").value(2))
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.totalPages").value(2));
    getAs(customer, "/" + number + "/entries?page=2147483647&size=100")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"?page=-1", "?size=0", "?size=101", "?page=abc", "?page=2147483648"})
  void refusesInvalidPages(String query) throws Exception {
    String number = openAccount(customer, 1);

    getAs(customer, "/" + number + "/entries" + query)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  void requiresASignedInCustomer() throws Exception {
    mvc.perform(get("/api/v1/accounts").header("X-Customer-Id", customer))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(
            get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, tokens.operator("olivia")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void refusesMalformedAccountNumbers() throws Exception {
    getAs(customer, "/abc")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  void accountsAreReadOnly() throws Exception {
    mvc.perform(
            post("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, tokens.customer(customer)))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void healthRevealsNoDetails() throws Exception {
    mvc.perform(get("/actuator/health/readiness"))
        .andExpect(status().isOk())
        .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
    mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
  }
}
