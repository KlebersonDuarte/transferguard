package io.github.klebersonduarte.transferguard.transfers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

@Component
class TransferWatchdog {

  private static final Logger LOG = LoggerFactory.getLogger(TransferWatchdog.class);
  private static final int BATCH_SIZE = 100;

  private final TransferService transfers;

  TransferWatchdog(TransferService transfers) {
    this.transfers = transfers;
  }

  @Scheduled(fixedDelayString = "${transferguard.watchdog.interval}")
  void handleOverdue() {
    try {
      while (transfers.handleOverdue(BATCH_SIZE) == BATCH_SIZE) {
        LOG.debug("Overdue batch handled");
      }
    } catch (DataAccessException | TransactionException e) {
      LOG.warn("Watchdog waiting for the database: {}", e.getClass().getSimpleName());
    }
  }
}
