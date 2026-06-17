package com.swiftpay.ledger.service;

import com.swiftpay.ledger.entity.Account;
import com.swiftpay.ledger.entity.EntryType;
import com.swiftpay.ledger.entity.LedgerEntryStatus;
import com.swiftpay.ledger.kafka.PaymentEvents;
import com.swiftpay.ledger.repository.AccountRepository;
import com.swiftpay.ledger.repository.LedgerEntryRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LedgerProcessorIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("swiftpay_test")
            .withUsername("swiftpay")
            .withPassword("swiftpay");

    @Container
    static KafkaContainer kafka = new KafkaContainer(
            DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired LedgerProcessor ledgerProcessor;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;

    @BeforeEach
    void seedAccounts() {
        accountRepository.save(Account.builder()
                .userId("ledger-user-001").balance(new BigDecimal("2000.00")).currency("USD").build());
        accountRepository.save(Account.builder()
                .userId("ledger-user-002").balance(new BigDecimal("500.00")).currency("USD").build());
    }

    @AfterEach
    void cleanup() {
        ledgerEntryRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    @Order(1)
    @DisplayName("Successful transfer: balances updated, COMPLETED ledger entries created")
    void processPayment_success_updatesBalancesAndWritesEntries() {
        var event = PaymentEvents.PaymentInitiated.builder()
                .transactionId("ledger-txn-001")
                .senderId("ledger-user-001")
                .receiverId("ledger-user-002")
                .amount(new BigDecimal("300.00"))
                .currency("USD")
                .initiatedAt(Instant.now())
                .build();

        ledgerProcessor.processPayment(event);

        // Verify balances
        Account sender = accountRepository.findById("ledger-user-001").orElseThrow();
        Account receiver = accountRepository.findById("ledger-user-002").orElseThrow();
        assertThat(sender.getBalance()).isEqualByComparingTo("1700.00");
        assertThat(receiver.getBalance()).isEqualByComparingTo("800.00");

        // Verify ledger entries
        var entries = ledgerEntryRepository.findByTransactionId("ledger-txn-001");
        assertThat(entries).hasSize(2);
        assertThat(entries).anyMatch(e ->
                e.getEntryType() == EntryType.DEBIT && e.getUserId().equals("ledger-user-001")
                && e.getStatus() == LedgerEntryStatus.COMPLETED
                && e.getBalanceAfter().compareTo(new BigDecimal("1700.00")) == 0);
        assertThat(entries).anyMatch(e ->
                e.getEntryType() == EntryType.CREDIT && e.getUserId().equals("ledger-user-002")
                && e.getStatus() == LedgerEntryStatus.COMPLETED
                && e.getBalanceAfter().compareTo(new BigDecimal("800.00")) == 0);
    }

    @Test
    @Order(2)
    @DisplayName("Idempotent: same transactionId processed twice does not double-debit")
    void processPayment_idempotent_skipsSecondExecution() {
        var event = PaymentEvents.PaymentInitiated.builder()
                .transactionId("ledger-txn-idem")
                .senderId("ledger-user-001")
                .receiverId("ledger-user-002")
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .initiatedAt(Instant.now())
                .build();

        ledgerProcessor.processPayment(event);
        ledgerProcessor.processPayment(event); // second call — should be skipped

        Account sender = accountRepository.findById("ledger-user-001").orElseThrow();
        assertThat(sender.getBalance()).isEqualByComparingTo("1900.00"); // only debited once

        List<?> entries = ledgerEntryRepository.findByTransactionId("ledger-txn-idem");
        assertThat(entries).hasSize(2); // only 2 entries, not 4
    }

    @Test
    @Order(3)
    @DisplayName("Insufficient funds: no balance change, FAILED entry written")
    void processPayment_insufficientFunds_writesFailedEntry() {
        var event = PaymentEvents.PaymentInitiated.builder()
                .transactionId("ledger-txn-fail")
                .senderId("ledger-user-002") // only 500
                .receiverId("ledger-user-001")
                .amount(new BigDecimal("9999.00"))
                .currency("USD")
                .initiatedAt(Instant.now())
                .build();

        ledgerProcessor.processPayment(event);

        // Balances must be unchanged
        Account sender = accountRepository.findById("ledger-user-002").orElseThrow();
        assertThat(sender.getBalance()).isEqualByComparingTo("500.00");

        // FAILED ledger entry must be present
        var entries = ledgerEntryRepository.findByTransactionId("ledger-txn-fail");
        assertThat(entries).isNotEmpty();
        assertThat(entries).anyMatch(e -> e.getStatus() == LedgerEntryStatus.FAILED);
    }
}
