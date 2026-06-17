package com.swiftpay.ledger.service;

import com.swiftpay.ledger.entity.*;
import com.swiftpay.ledger.exception.InsufficientFundsException;
import com.swiftpay.ledger.exception.UserNotFoundException;
import com.swiftpay.ledger.kafka.PaymentEvents;
import com.swiftpay.ledger.kafka.PaymentStatusProducer;
import com.swiftpay.ledger.repository.AccountRepository;
import com.swiftpay.ledger.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class LedgerProcessor {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final PaymentStatusProducer statusProducer;

    /**
     * Atomically debits the sender and credits the receiver.
     * On any failure, publishes PaymentFailed and records a FAILED ledger entry.
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void processPayment(PaymentEvents.PaymentInitiated event) {
        log.info("Processing payment: transactionId={}", event.getTransactionId());

        // Idempotency guard — skip if already processed
        if (ledgerEntryRepository.existsByTransactionId(event.getTransactionId())) {
            log.warn("Payment already processed (idempotent skip): transactionId={}", event.getTransactionId());
            return;
        }

        try {
            // Lock sender and receiver rows for the duration of this transaction
            Account sender = accountRepository.findByUserIdWithLock(event.getSenderId())
                    .orElseThrow(() -> new UserNotFoundException("Sender not found: " + event.getSenderId()));

            Account receiver = accountRepository.findByUserIdWithLock(event.getReceiverId())
                    .orElseThrow(() -> new UserNotFoundException("Receiver not found: " + event.getReceiverId()));

            // Validate sufficient funds
            if (sender.getBalance().compareTo(event.getAmount()) < 0) {
                throw new InsufficientFundsException(
                        "Insufficient funds for sender=" + event.getSenderId() +
                        ": available=" + sender.getBalance() + ", needed=" + event.getAmount());
            }

            // Atomic balance update
            sender.setBalance(sender.getBalance().subtract(event.getAmount()));
            receiver.setBalance(receiver.getBalance().add(event.getAmount()));
            accountRepository.save(sender);
            accountRepository.save(receiver);

            // Immutable ledger entries
            ledgerEntryRepository.save(LedgerEntry.builder()
                    .transactionId(event.getTransactionId())
                    .userId(event.getSenderId())
                    .entryType(EntryType.DEBIT)
                    .amount(event.getAmount())
                    .currency(event.getCurrency())
                    .balanceAfter(sender.getBalance())
                    .status(LedgerEntryStatus.COMPLETED)
                    .build());

            ledgerEntryRepository.save(LedgerEntry.builder()
                    .transactionId(event.getTransactionId())
                    .userId(event.getReceiverId())
                    .entryType(EntryType.CREDIT)
                    .amount(event.getAmount())
                    .currency(event.getCurrency())
                    .balanceAfter(receiver.getBalance())
                    .status(LedgerEntryStatus.COMPLETED)
                    .build());

            log.info("Payment completed: transactionId={}, sender={} → receiver={}, amount={}",
                    event.getTransactionId(), event.getSenderId(), event.getReceiverId(), event.getAmount());

            // Publish success event
            statusProducer.publishStatusUpdate(PaymentEvents.PaymentStatusUpdate.builder()
                    .transactionId(event.getTransactionId())
                    .status("COMPLETED")
                    .processedAt(Instant.now())
                    .build());

        } catch (InsufficientFundsException | UserNotFoundException ex) {
            log.warn("Payment failed (business rule): transactionId={}, reason={}",
                    event.getTransactionId(), ex.getMessage());
            handleFailure(event, ex.getMessage());

        } catch (Exception ex) {
            log.error("Payment failed (system error): transactionId={}, error={}",
                    event.getTransactionId(), ex.getMessage(), ex);
            handleFailure(event, "System error: " + ex.getMessage());
            throw ex; // rethrow so Kafka can retry
        }
    }

    private void handleFailure(PaymentEvents.PaymentInitiated event, String reason) {
        try {
            ledgerEntryRepository.save(LedgerEntry.builder()
                    .transactionId(event.getTransactionId())
                    .userId(event.getSenderId())
                    .entryType(EntryType.DEBIT)
                    .amount(event.getAmount())
                    .currency(event.getCurrency())
                    .balanceAfter(accountRepository.findById(event.getSenderId())
                            .map(Account::getBalance)
                            .orElse(event.getAmount().negate()))
                    .status(LedgerEntryStatus.FAILED)
                    .failureReason(reason)
                    .build());
        } catch (Exception e) {
            log.error("Failed to persist failure ledger entry: {}", e.getMessage());
        }

        statusProducer.publishStatusUpdate(PaymentEvents.PaymentStatusUpdate.builder()
                .transactionId(event.getTransactionId())
                .status("FAILED")
                .failureReason(reason)
                .processedAt(Instant.now())
                .build());
    }
}
