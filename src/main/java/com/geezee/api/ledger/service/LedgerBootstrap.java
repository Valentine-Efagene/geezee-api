package com.geezee.api.ledger.service;

import com.geezee.api.ledger.repository.LedgerRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
class LedgerBootstrap implements ApplicationRunner {
    private record Account(String code, String name, String type, int sort) {}
    private static final List<Account> ACCOUNTS = List.of(
            new Account("1100","PaystackClearing","asset",10),
            new Account("1200","BankAndCash","asset",20),
            new Account("2100","CustomerDeposits","liability",50),
            new Account("4000","ProductSales","revenue",100),
            new Account("4100","ShippingIncome","revenue",110),
            new Account("4200","CancellationFees","revenue",120),
            new Account("4900","ProductRefunds","contra_revenue",200),
            new Account("4910","ShippingRefunds","contra_revenue",210),
            new Account("5100","PaystackFees","contra_revenue",220));
    private final LedgerRepository ledger;
    LedgerBootstrap(LedgerRepository ledger) { this.ledger = ledger; }

    @Override public void run(ApplicationArguments arguments) {
        try {
            for (var account : ACCOUNTS) ledger.seedAccount(UUID.randomUUID().toString(),account.code(),account.name(),account.type(),account.sort());
        } catch (RuntimeException ex) {
            // Keep liveness available; posting also checks the chart before committing a payment.
            LoggerFactory.getLogger(LedgerBootstrap.class).warn("Unable to seed ledger accounts",ex);
        }
    }
}
