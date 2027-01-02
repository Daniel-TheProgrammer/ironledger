package dev.ironledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the Ironledger modular monolith. */
@SpringBootApplication
public class IronledgerApplication {

  public static void main(String[] args) {
    SpringApplication.run(IronledgerApplication.class, args);
  }
}
