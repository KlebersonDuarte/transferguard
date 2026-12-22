package io.github.klebersonduarte.transferguard.transfers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import io.github.klebersonduarte.transferguard.testsupport.TestInfrastructure;
import io.github.klebersonduarte.transferguard.testsupport.TokenIssuer;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureTracing
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
abstract class IntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired TokenIssuer tokens;

  final String customer = "customer-" + UUID.randomUUID();

  ResultActions submit(String key, String body) throws Exception {
    return mvc.perform(
        post("/api/v1/transfers")
            .header(HttpHeaders.AUTHORIZATION, tokens.customer(customer))
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  ResultActions getAs(String customerId, String path) throws Exception {
    return mvc.perform(
        get("/api/v1/transfers" + path)
            .header(HttpHeaders.AUTHORIZATION, tokens.customer(customerId)));
  }

  static String order(long amountCents) {
    return """
    {"sourceAccountNumber":"100001","destinationAccountNumber":"100002","amountCents":%d}
    """
        .formatted(amountCents);
  }

  static UUID idOf(MvcResult result) throws Exception {
    return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
  }

  UUID newTransfer() throws Exception {
    return idOf(submit(UUID.randomUUID().toString(), order(15_000)).andReturn());
  }
}
