package io.github.klebersonduarte.transferguard.common.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler
  ProblemDetail handle(ApiException exception) {
    return problem(exception.status(), exception.code(), exception.getMessage());
  }

  @ExceptionHandler({
    DataAccessResourceFailureException.class,
    TransactionException.class,
    AuthenticationServiceException.class
  })
  ProblemDetail handleOutage(RuntimeException exception) {
    LOG.warn("Dependency unavailable: {}", exception.getClass().getSimpleName());
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        codeFor(HttpStatus.SERVICE_UNAVAILABLE),
        "The service is temporarily unavailable.");
  }

  @ExceptionHandler
  ProblemDetail handle(AuthenticationException exception) {
    return problem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "A valid access token is required.");
  }

  @ExceptionHandler
  ProblemDetail handle(AccessDeniedException exception) {
    return problem(
        HttpStatus.FORBIDDEN, codeFor(HttpStatus.FORBIDDEN), "Your role does not allow this.");
  }

  @ExceptionHandler
  ProblemDetail handleUnexpected(Exception exception) {
    LOG.error("Unexpected error", exception);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR,
        codeFor(HttpStatus.INTERNAL_SERVER_ERROR),
        "An unexpected error occurred.");
  }

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception exception,
      Object body,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ResponseEntity<Object> response =
        super.handleExceptionInternal(exception, body, headers, status, request);
    if (response != null && response.getBody() instanceof ProblemDetail problem) {
      problem.setProperty("code", codeFor(status));
    }
    return response;
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }

  private static String codeFor(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> "INVALID_REQUEST";
      case 500 -> "INTERNAL_ERROR";
      default -> HttpStatus.valueOf(status.value()).name();
    };
  }
}
