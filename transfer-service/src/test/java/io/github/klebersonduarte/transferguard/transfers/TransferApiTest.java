package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.klebersonduarte.transferguard.testsupport.Concurrently;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class TransferApiTest extends IntegrationTest {

  @Test
  void acceptsATransferForLaterProcessing() throws Exception {
    MvcResult result =
        submit("key-1", order(15_000))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.status").value("PENDING_RESERVATION"))
            .andExpect(jsonPath("$.amountCents").value(15_000))
            .andExpect(jsonPath("$.currency").value("BRL"))
            .andExpect(jsonPath("$.reasonCodes", hasSize(0)))
            .andReturn();

    assertThat(result.getResponse().getHeader("Location")).endsWith("/" + idOf(result));
  }

  @Test
  void repeatedRequestReturnsTheOriginalTransfer() throws Exception {
    UUID original = idOf(submit("key-1", order(15_000)).andReturn());

    submit("key-1", order(15_000))
        .andExpect(status().isOk())
        .andExpect(header().string("Location", endsWith("/" + original)))
        .andExpect(jsonPath("$.id").value(original.toString()));
  }

  @Test
  void sameKeyWithOtherContentIsAConflict() throws Exception {
    submit("key-1", order(15_000));

    submit("key-1", order(15_001))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
  }

  @Test
  void customersDoNotShareKeys() throws Exception {
    submit("key-1", order(15_000));

    mvc.perform(
            post("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, tokens.customer("other-" + customer))
                .header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(order(99)))
        .andExpect(status().isAccepted());
  }

  @Test
  void oneHundredSimultaneousRepetitionsCreateOneTransfer() throws Exception {
    List<MvcResult> results =
        Concurrently.run(100, i -> () -> submit("key-1", order(15_000)).andReturn());

    assertThat(results)
        .extracting(result -> result.getResponse().getStatus())
        .containsOnlyOnce(202);
    assertThat(results)
        .extracting(result -> result.getResponse().getStatus())
        .containsOnly(200, 202);
    assertThat(results).extracting(IntegrationTest::idOf).containsOnly(idOf(results.getFirst()));
    getAs(customer, "").andExpect(jsonPath("$.totalElements").value(1));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{}",
        "not json",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\"}",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\",\"amountCents\":0}",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\",\"amountCents\":-1}",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\",\"amountCents\":1.5}",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\",\"amountCents\":\"15\"}",
        "{\"sourceAccountNumber\":\"1\",\"destinationAccountNumber\":\"2\",\"amountCents\":9223372036854775808}",
        "{\"sourceAccountNumber\":\"x\",\"destinationAccountNumber\":\"2\",\"amountCents\":1}",
        "{\"destinationAccountNumber\":\"2\",\"amountCents\":1}"
      })
  void refusesInvalidOrders(String body) throws Exception {
    submit("key-1", body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  void refusesATransferToTheSameAccount() throws Exception {
    submit(
            "key-1",
            """
            {"sourceAccountNumber":"1","destinationAccountNumber":"1","amountCents":1}
            """)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));
  }

  @Test
  void requiresAValidIdempotencyKey() throws Exception {
    mvc.perform(
            post("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, tokens.customer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content(order(1)))
        .andExpect(status().isBadRequest());
    submit(" ", order(1)).andExpect(status().isBadRequest());
    submit("k".repeat(101), order(1)).andExpect(status().isBadRequest());
  }

  @Test
  void transfersOfOtherCustomersAreNotFound() throws Exception {
    UUID id = newTransfer();

    getAs(customer, "/" + id).andExpect(status().isOk());
    for (String path : new String[] {"/" + id, "/" + id + "/history", "/" + UUID.randomUUID()}) {
      getAs("someone-else", path)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
  }

  @Test
  void listsOwnTransfersNewestFirst() throws Exception {
    UUID first = newTransfer();
    UUID second = newTransfer();

    getAs(customer, "?size=1").andExpect(jsonPath("$.content[*].id", contains(second.toString())));
    getAs(customer, "?size=1&page=1")
        .andExpect(jsonPath("$.content[*].id", contains(first.toString())))
        .andExpect(jsonPath("$.totalPages").value(2));
    getAs(customer, "?status=COMPLETED").andExpect(jsonPath("$.content", hasSize(0)));
    getAs(customer, "?status=PENDING_RESERVATION").andExpect(jsonPath("$.content", hasSize(2)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"?status=UNKNOWN", "?page=-1", "?size=0", "?size=101", "/not-a-uuid"})
  void refusesInvalidQueries(String path) throws Exception {
    getAs(customer, path)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }
}
