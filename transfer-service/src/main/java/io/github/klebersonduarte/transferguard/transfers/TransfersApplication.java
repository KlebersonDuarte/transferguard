package io.github.klebersonduarte.transferguard.transfers;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "io.github.klebersonduarte.transferguard")
public class TransfersApplication {

  public static void main(String[] args) {
    SpringApplication.run(TransfersApplication.class, args);
  }
}
