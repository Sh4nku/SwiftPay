package com.swiftpay.gateway.service;

import com.swiftpay.gateway.dto.PaymentDtos;
import com.swiftpay.gateway.entity.Account;
import com.swiftpay.gateway.entity.Payment;
import com.swiftpay.gateway.entity.PaymentStatus;
import com.swiftpay.gateway.exception.DuplicateTransactionException;
import com.swiftpay.gateway.exception.InsufficientFundsException;
import com.swiftpay.gateway.exception.UserNotFoundException;
import com.swiftpay.gateway.kafka.PaymentProducer;
import com.swiftpay.gateway.repository.AccountRepository;
import com.swiftpay.gateway.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private IdempotencyService idempotencyService;
    @Mock private PaymentProducer paymentProducer;

    @InjectMocks
    private PaymentService paymentService;

    private PaymentDtos.PaymentRequest request;
    private Account senderAccount;
    private Account receiverAccount;

    @BeforeEach
    void setup() {
        request = PaymentDtos.PaymentRequest.builder()
                .transactionId("txn-001")
                .senderId("user-001")
                .receiverId("user-002")
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .build();

        senderAccount = Account.builder()
                .userId("user-001")
                .balance(new BigDecimal("1000.00"))
                .currency("USD")
                .build();

        receiverAccount = Account.builder()
                .userId("user-002")
                .balance(new BigDecimal("500.00"))
                .currency("USD")
                .build();
    }

    @Test
    @DisplayName("Happy path — payment is initiated, saved as PENDING, Kafka event published")
    void initiatePayment_success() {
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(false);
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(null);
        when(accountRepository.findById("user-001")).thenReturn(Optional.of(senderAccount));
        when(accountRepository.existsById("user-002")).thenReturn(true);

        Payment saved = Payment.builder()
                .id(UUID.randomUUID())
                .transactionId("txn-001")
                .senderId("user-001")
                .receiverId("user-002")
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .status(PaymentStatus.PENDING)
                .build();
        when(paymentRepository.save(any(Payment.class))).thenReturn(saved);

        PaymentDtos.PaymentResponse response = paymentService.initiatePayment(request);

        assertThat(response.getTransactionId()).isEqualTo("txn-001");
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(idempotencyService).markProcessed("txn-001");
        verify(paymentProducer).publishPaymentInitiated(any());
    }

    @Test
    @DisplayName("Duplicate transactionId returns existing payment record")
    void initiatePayment_duplicate_throwsDuplicateTransactionException() {
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(true);
        when(paymentRepository.findByTransactionId("txn-001")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.initiatePayment(request))
                .isInstanceOf(DuplicateTransactionException.class)
                .hasMessageContaining("txn-001");

        verify(paymentRepository, never()).save(any());
        verify(paymentProducer, never()).publishPaymentInitiated(any());
    }

    @Test
    @DisplayName("Insufficient funds — throws InsufficientFundsException")
    void initiatePayment_insufficientFunds_throws() {
        senderAccount.setBalance(new BigDecimal("50.00")); // less than 100
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(false);
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(null);
        when(accountRepository.findById("user-001")).thenReturn(Optional.of(senderAccount));

        assertThatThrownBy(() -> paymentService.initiatePayment(request))
                .isInstanceOf(InsufficientFundsException.class);

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Sender not found — throws UserNotFoundException")
    void initiatePayment_senderNotFound_throws() {
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(false);
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(null);
        when(accountRepository.findById("user-001")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.initiatePayment(request))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("user-001");
    }

    @Test
    @DisplayName("Receiver not found — throws UserNotFoundException")
    void initiatePayment_receiverNotFound_throws() {
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(false);
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(new BigDecimal("1000.00"));
        when(accountRepository.existsById("user-002")).thenReturn(false);

        assertThatThrownBy(() -> paymentService.initiatePayment(request))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("user-002");
    }

    @Test
    @DisplayName("Balance cache hit is used instead of DB query")
    void initiatePayment_usesCachedBalance() {
        when(idempotencyService.isDuplicate("txn-001")).thenReturn(false);
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(new BigDecimal("1000.00"));
        when(accountRepository.existsById("user-002")).thenReturn(true);

        Payment saved = Payment.builder().id(UUID.randomUUID()).transactionId("txn-001")
                .senderId("user-001").receiverId("user-002")
                .amount(new BigDecimal("100.00")).currency("USD").status(PaymentStatus.PENDING).build();
        when(paymentRepository.save(any())).thenReturn(saved);

        paymentService.initiatePayment(request);

        // Should NOT query DB for sender balance when cache hits
        verify(accountRepository, never()).findById("user-001");
    }
}
