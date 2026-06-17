package com.swiftpay.gateway.service;

import com.swiftpay.gateway.dto.PaymentDtos;
import com.swiftpay.gateway.entity.Account;
import com.swiftpay.gateway.entity.Payment;
import com.swiftpay.gateway.entity.PaymentStatus;
import com.swiftpay.gateway.exception.DuplicateTransactionException;
import com.swiftpay.gateway.exception.InsufficientFundsException;
import com.swiftpay.gateway.exception.PaymentNotFoundException;
import com.swiftpay.gateway.exception.UserNotFoundException;
import com.swiftpay.gateway.kafka.PaymentEvents;
import com.swiftpay.gateway.kafka.PaymentProducer;
import com.swiftpay.gateway.repository.AccountRepository;
import com.swiftpay.gateway.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final AccountRepository accountRepository;
    private final IdempotencyService idempotencyService;
    private final PaymentProducer paymentProducer;

    @Transactional
    public PaymentDtos.PaymentResponse initiatePayment(PaymentDtos.PaymentRequest request) {
        log.info("Initiating payment: transactionId={}, sender={}, receiver={}, amount={}",
                request.getTransactionId(), request.getSenderId(), request.getReceiverId(), request.getAmount());

        // 1. Idempotency check via Redis
        if (idempotencyService.isDuplicate(request.getTransactionId())) {
            log.warn("Duplicate transaction detected: transactionId={}", request.getTransactionId());
            // Return existing payment record
            return paymentRepository.findByTransactionId(request.getTransactionId())
                    .map(this::toResponse)
                    .orElseThrow(() -> new DuplicateTransactionException(
                            "Duplicate transactionId: " + request.getTransactionId()));
        }

        // 2. Validate sender exists and has sufficient balance
        BigDecimal senderBalance = getSenderBalance(request.getSenderId());
        if (senderBalance.compareTo(request.getAmount()) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient funds: available=" + senderBalance + ", requested=" + request.getAmount());
        }

        // 3. Validate receiver exists
        if (!accountRepository.existsById(request.getReceiverId())) {
            throw new UserNotFoundException("Receiver not found: " + request.getReceiverId());
        }

        // 4. Save PENDING payment to PostgreSQL
        Payment payment = Payment.builder()
                .transactionId(request.getTransactionId())
                .senderId(request.getSenderId())
                .receiverId(request.getReceiverId())
                .amount(request.getAmount())
                .currency(request.getCurrency().toUpperCase())
                .status(PaymentStatus.PENDING)
                .build();
        payment = paymentRepository.save(payment);

        // 5. Mark idempotency key in Redis (24h TTL)
        idempotencyService.markProcessed(request.getTransactionId());

        // 6. Publish PaymentInitiated event to Kafka
        PaymentEvents.PaymentInitiated event = PaymentEvents.PaymentInitiated.builder()
                .transactionId(request.getTransactionId())
                .senderId(request.getSenderId())
                .receiverId(request.getReceiverId())
                .amount(request.getAmount())
                .currency(request.getCurrency().toUpperCase())
                .initiatedAt(Instant.now())
                .build();
        paymentProducer.publishPaymentInitiated(event);

        log.info("Payment initiated successfully: transactionId={}, paymentId={}",
                request.getTransactionId(), payment.getId());

        return toResponse(payment);
    }

    @Transactional(readOnly = true)
    public PaymentDtos.PaymentResponse getPayment(UUID id) {
        return paymentRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + id));
    }

    @Transactional(readOnly = true)
    public PaymentDtos.PaymentResponse getPaymentByTransactionId(String transactionId) {
        return paymentRepository.findByTransactionId(transactionId)
                .map(this::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: transactionId=" + transactionId));
    }

    private BigDecimal getSenderBalance(String senderId) {
        // Try Redis cache first
        BigDecimal cached = idempotencyService.getCachedBalance(senderId);
        if (cached != null) {
            log.debug("Cache hit for sender balance: userId={}", senderId);
            return cached;
        }

        // Fall back to DB
        Account account = accountRepository.findById(senderId)
                .orElseThrow(() -> new UserNotFoundException("Sender not found: " + senderId));

        // Cache the result
        idempotencyService.cacheBalance(senderId, account.getBalance());
        return account.getBalance();
    }

    private PaymentDtos.PaymentResponse toResponse(Payment payment) {
        return PaymentDtos.PaymentResponse.builder()
                .id(payment.getId())
                .transactionId(payment.getTransactionId())
                .senderId(payment.getSenderId())
                .receiverId(payment.getReceiverId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .status(payment.getStatus())
                .failureReason(payment.getFailureReason())
                .createdAt(payment.getCreatedAt())
                .updatedAt(payment.getUpdatedAt())
                .build();
    }
}
