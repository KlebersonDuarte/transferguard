package io.github.klebersonduarte.transferguard.accounts.hold;

/** The requested operation does not fit the current state of the hold. */
public class HoldStateException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public HoldStateException(String message) {
    super(message);
  }
}
