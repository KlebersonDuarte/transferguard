package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class TransferStreamTest extends IntegrationTest {

  private static final long STREAM_TIMEOUT_MILLIS = 5_000;

  @Autowired TransferService service;

  @Test
  void deliversEachStepAsItHappensAndEndsAtTheOutcome() throws Exception {
    UUID id = newTransfer();
    MvcResult stream = open(id, 0).andExpect(request().asyncStarted()).andReturn();

    service.fundsReserved(id);
    service.riskDeclined(id, List.of("AMOUNT_LIMIT_EXCEEDED"));
    service.fundsReleased(id);

    assertThat(contentOf(stream))
        .containsSubsequence(
            "id:1",
            "\"toStatus\":\"PENDING_RESERVATION\"",
            "id:2",
            "\"toStatus\":\"PENDING_RISK\"",
            "id:3",
            "\"toStatus\":\"RELEASING\"",
            "id:4",
            "\"toStatus\":\"DECLINED\"",
            "AMOUNT_LIMIT_EXCEEDED");
  }

  @Test
  void continuesAfterTheLastReceivedStep() throws Exception {
    UUID id = newTransfer();
    service.reservationRejected(id, "INSUFFICIENT_FUNDS");

    assertThat(contentOf(open(id, 1).andReturn()))
        .contains("id:2", "\"toStatus\":\"DECLINED\"")
        .doesNotContain("id:1");
  }

  @Test
  void anotherCustomerDoesNotFindTheStream() throws Exception {
    UUID id = newTransfer();

    mvc.perform(
            get("/api/v1/transfers/{id}/stream", id)
                .header(HttpHeaders.AUTHORIZATION, tokens.customer("other-" + customer))
                .header(HttpHeaders.ACCEPT, "text/event-stream"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  private ResultActions open(UUID id, int lastStep) throws Exception {
    return mvc.perform(
        get("/api/v1/transfers/{id}/stream", id)
            .header(HttpHeaders.AUTHORIZATION, tokens.customer(customer))
            .header("Last-Event-ID", lastStep));
  }

  private static String contentOf(MvcResult stream) throws Exception {
    stream.getAsyncResult(STREAM_TIMEOUT_MILLIS);
    return stream.getResponse().getContentAsString();
  }
}
