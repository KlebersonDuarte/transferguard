package io.github.klebersonduarte.transferguard.testsupport;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

public class TokenIssuer implements AutoCloseable {

  static final String ISSUER = "http://issuer.test/realms/transferguard";

  private final RSAKey key = newKey("current");
  private final HttpServer server;
  private volatile boolean available = true;

  TokenIssuer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    byte[] keys = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
    server.createContext(
        "/keys",
        exchange -> {
          exchange.sendResponseHeaders(available ? 200 : 503, available ? keys.length : -1);
          if (available) {
            exchange.getResponseBody().write(keys);
          }
          exchange.close();
        });
    server.start();
  }

  String keysUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/keys";
  }

  public void setAvailable(boolean available) {
    this.available = available;
  }

  public String customer(String subject) {
    return bearer(token(claims -> claims.subject(subject).claim("roles", List.of("customer"))));
  }

  public String operator(String subject) {
    return bearer(token(claims -> claims.subject(subject).claim("roles", List.of("operator"))));
  }

  public String token(Consumer<JWTClaimsSet.Builder> changes) {
    return token(key, changes);
  }

  public String token(RSAKey signingKey, Consumer<JWTClaimsSet.Builder> changes) {
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .audience("transferguard-api")
            .subject("ana")
            .claim("roles", List.of("customer"))
            .expirationTime(Date.from(Instant.now().plusSeconds(300)));
    changes.accept(claims);
    var header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build();
    var token = new SignedJWT(header, claims.build());
    try {
      token.sign(new RSASSASigner(signingKey));
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
    return token.serialize();
  }

  public RSAKey publicKey() {
    return key.toPublicJWK();
  }

  public static String bearer(String token) {
    return "Bearer " + token;
  }

  public static RSAKey newKey(String id) {
    try {
      return new RSAKeyGenerator(2048).keyID(id).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
