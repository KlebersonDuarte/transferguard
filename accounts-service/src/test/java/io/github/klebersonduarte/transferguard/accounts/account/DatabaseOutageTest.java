package io.github.klebersonduarte.transferguard.accounts.account;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.klebersonduarte.transferguard.common.security.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.TransactionSystemException;

@WebMvcTest(AccountController.class)
@Import(SecurityConfiguration.class)
class DatabaseOutageTest {

  private static final RequestPostProcessor CUSTOMER =
      jwt().authorities(new SimpleGrantedAuthority("ROLE_customer"));

  @Autowired MockMvc mvc;
  @MockitoBean AccountRepository accounts;
  @MockitoBean StatementRepository statements;

  @Test
  void databaseOutageIsTemporary() throws Exception {
    when(accounts.findByOwner(any()))
        .thenThrow(new CannotGetJdbcConnectionException("secret-host:5432 refused"));

    mvc.perform(get("/api/v1/accounts").with(CUSTOMER))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
        .andExpect(content().string(not(containsString("secret-host"))));
  }

  @Test
  void connectionLostDuringATransactionIsTemporary() throws Exception {
    when(accounts.findByOwner(any())).thenThrow(new TransactionSystemException("rollback failed"));

    mvc.perform(get("/api/v1/accounts").with(CUSTOMER))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void unexpectedErrorsDoNotLeakDetails() throws Exception {
    when(accounts.findByOwner(any())).thenThrow(new IllegalStateException("internal detail"));

    mvc.perform(get("/api/v1/accounts").with(CUSTOMER))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("internal detail"))));
  }
}
