package io.github.klebersonduarte.transferguard.accounts.hold;

public class HoldStateException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public HoldStateException(String message) {
    super(message);
  }
}
