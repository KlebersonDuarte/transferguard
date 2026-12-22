package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.testsupport.TokenIssuer.bearer;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import io.github.klebersonduarte.transferguard.testsupport.TokenIssuer;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

class AccessTest extends IntegrationTest {

  private static final String TRANSFERS = "/api/v1/transfers";

  private ResultActions getWith(String authorization, String path) throws Exception {
    return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, authorization));
  }

  private void expectUnauthenticated(ResultActions result) throws Exception {
    result
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void requestWithoutATokenIsUnauthenticated() throws Exception {
    expectUnauthenticated(mvc.perform(get(TRANSFERS)));
    expectUnauthenticated(mvc.perform(get(TRANSFERS).header("X-Customer-Id", customer)));
    expectUnauthenticated(
        mvc.perform(get(TRANSFERS).queryParam("access_token", tokens.token(claims -> {}))));
  }

  @Test
  void invalidTokensAreRefused() throws Exception {
    Date past = Date.from(Instant.now().minusSeconds(120));
    Map<String, String> invalid =
        Map.of(
            "garbage", "garbage",
            "expired", tokens.token(claims -> claims.expirationTime(past)),
            "other issuer", tokens.token(claims -> claims.issuer("http://other")),
            "other audience", tokens.token(claims -> claims.audience("account")),
            "no audience", tokens.token(claims -> claims.audience((String) null)),
            "no subject", tokens.token(claims -> claims.subject(null)),
            "forged", tokens.token(TokenIssuer.newKey("current"), claims -> {}),
            "unknown key", tokens.token(TokenIssuer.newKey("other"), claims -> {}),
            "unsigned", unsigned(),
            "public key used as a secret", signedWithThePublicKey());

    for (var token : invalid.entrySet()) {
      try {
        expectUnauthenticated(getWith(bearer(token.getValue()), TRANSFERS));
      } catch (AssertionError e) {
        throw new AssertionError("accepted: " + token.getKey(), e);
      }
    }
  }

  private String unsigned() throws ParseException {
    return new PlainJWT(claimsOf(tokens.token(claims -> {}))).serialize();
  }

  private String signedWithThePublicKey() throws ParseException, JOSEException {
    var token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("current").build(),
            claimsOf(tokens.token(claims -> {})));
    token.sign(new MACSigner(tokens.publicKey().toRSAPublicKey().getEncoded()));
    return token.serialize();
  }

  private static JWTClaimsSet claimsOf(String token) throws ParseException {
    return SignedJWT.parse(token).getJWTClaimsSet();
  }

  @Test
  void eachRoleUsesOnlyItsOwnEndpoints() throws Exception {
    String noRole = bearer(tokens.token(claims -> claims.claim("roles", null)));
    String unknownRole = bearer(tokens.token(claims -> claims.claim("roles", List.of("admin"))));

    getWith(tokens.customer(customer), TRANSFERS).andExpect(status().isOk());
    for (String authorization : List.of(tokens.operator("olivia"), noRole, unknownRole)) {
      getWith(authorization, TRANSFERS)
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
    for (String path : List.of("/api/v1/operations/transfers", "/api/v1/operations/dead-letters")) {
      expectUnauthenticated(mvc.perform(get(path)));
      getWith(tokens.operator("olivia"), path).andExpect(status().isOk());
      getWith(tokens.customer(customer), path).andExpect(status().isForbidden());
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"/", "/unknown", "/actuator", "/actuator/env"})
  void unlistedPathsAreClosed(String path) throws Exception {
    expectUnauthenticated(mvc.perform(get(path)));
    getWith(tokens.customer(customer), path).andExpect(status().isForbidden());
  }

  @Test
  void healthIsPublic() throws Exception {
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
  }

  @Test
  void unavailableSigningKeysAreATemporaryFailure() throws Exception {
    String withNewKey = bearer(tokens.token(TokenIssuer.newKey("rotated"), claims -> {}));
    tokens.setAvailable(false);
    try {
      getWith(withNewKey, TRANSFERS)
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    } finally {
      tokens.setAvailable(true);
    }
  }
}
