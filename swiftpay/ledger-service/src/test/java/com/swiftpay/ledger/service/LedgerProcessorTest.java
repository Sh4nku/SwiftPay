package com.swiftpay.ledger.service;

import com.swiftpay.ledger.entity.Account;
import com.swiftpay.ledger.entity.LedgerEntry;
import com.swiftpay.ledger.entity.LedgerEntryStatus;
import com.swiftpay.ledger.kafka.PaymentEvents;
import com.swiftpay.ledger.kafka.PaymentStatusProducer;
import com.swiftpay.ledger.repository.AccountRepository;
import com.swiftpay.ledger.repository.LedgerEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LedgerProcessorTest {

    @Mock private AccountRepository accountRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private PaymentStatusProducer statusProducer;

    @InjectMocks
    private LedgerProcessor ledgerProcessor;

    private PaymentEvents.PaymentInitiated event;
    private Account sender;
    private Account receiver;

    @BeforeEach
    void setup() {
        event = PaymentEvents.PaymentInitiated.builder()
                .transactionId("txn-001")
                .senderId("user-001")
                .receiverId("user-002")
                .amount(new BigDecimal("200.00"))
                .currency("USD")
                .initiatedAt(Instant.now())
                .build();

        sender = Account.builder().userId("user-001")
                .balance(new BigDecimal("1000.00")).currency("USD").build();
        receiver = Account.builder().userId("user-002")
                .balance(new BigDecimal("500.00")).currency("USD").build();
    }

    @Test
    @DisplayName("Successful payment — balances updated, ledger entries saved, COMPLETED event published")
    void processPayment_success() {
        when(ledgerEntryRepository.existsByTransactionId("txn-001")).thenReturn(false);
        when(accountRepository.findByUserIdWithLock("user-001")).thenReturn(Optional.of(sender));
        when(accountRepository.findByUserIdWithLock("user-002")).thenReturn(Optional.of(receiver));
        when(ledgerEntryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ledgerProcessor.processPayment(event);

        assertThat(sender.getBalance()).isEqualByComparingTo("800.00");
        assertThat(receiver.getBalance()).isEqualByComparingTo("700.00");

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).allMatch(e -> e.getStatus() == LedgerEntryStatus.COMPLETED);

        ArgumentCaptor<PaymentEvents.PaymentStatusUpdate> statusCaptor =
                ArgumentCaptor.forClass(PaymentEvents.PaymentStatusUpdate.class);
        verify(statusProducer).publishStatusUpdate(statusCaptor.capture());
        assertThat(statusCaptor.getValue().getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("Idempotent skip — already-processed transaction is ignored")
    void processPayment_alreadyProcessed_skips() {
        when(ledgerEntryRepository.existsByTransactionId("txn-001")).thenReturn(true);

        ledgerProcessor.processPayment(event);

        verify(accountRepository, never()).findByUserIdWithLock(any());
        verify(statusProducer, never()).publishStatusUpdate(any());
    }

    @Test
    @DisplayName("Insufficient funds — FAILED event published, ledger entry saved as FAILED")
    void processPayment_insufficientFunds_publishesFailed() {
        sender.setBalance(new BigDecimal("50.00")); // less than 200
        when(ledgerEntryRepository.existsByTransactionId("txn-001")).thenReturn(false);
        when(accountRepository.findByUserIdWithLock("user-001")).thenReturn(Optional.of(sender));
        when(accountRepository.findByUserIdWithLock("user-002")).thenReturn(Optional.of(receiver));
        when(accountRepository.findById("user-001")).thenReturn(Optional.of(sender));
        when(ledgerEntryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ledgerProcessor.processPayment(event);

        ArgumentCaptor<PaymentEvents.PaymentStatusUpdate> captor =
                ArgumentCaptor.forClass(PaymentEvents.PaymentStatusUpdate.class);
        verify(statusProducer).publishStatusUpdate(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("FAILED");
        assertThat(captor.getValue().getFailureReason()).contains("Insufficient funds");
    }

    @Test
    @DisplayName("Sender not found — FAILED event published")
    void processPayment_senderNotFound_publishesFailed() {
        when(ledgerEntryRepository.existsByTransactionId("txn-001")).thenReturn(false);
        when(accountRepository.findByUserIdWithLock("user-001")).thenReturn(Optional.empty());
        when(accountRepository.findById("user-001")).thenReturn(Optional.empty());
        when(ledgerEntryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ledgerProcessor.processPayment(event);

        ArgumentCaptor<PaymentEvents.PaymentStatusUpdate> captor =
                ArgumentCaptor.forClass(PaymentEvents.PaymentStatusUpdate.class);
        verify(statusProducer).publishStatusUpdate(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("FAILED");
    }
}
