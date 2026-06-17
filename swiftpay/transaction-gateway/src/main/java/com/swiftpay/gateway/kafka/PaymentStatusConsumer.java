package com.swiftpay.gateway.kafka;

import com.swiftpay.gateway.entity.PaymentStatus;
import com.swiftpay.gateway.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentStatusConsumer {

    private final PaymentRepository paymentRepository;

    @RetryableTopic(
            attempts = "3",
            backoff = @Backoff(delay = 1000, multiplier = 2),
            dltTopicSuffix = "-dlt"
    )
    @KafkaListener(
            topics = "${swiftpay.kafka.topics.payment-status}",
            groupId = "${spring.kafka.consumer.group-id}-gateway",
            containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onPaymentStatusUpdate(PaymentEvents.PaymentStatusUpdate event) {
        log.info("Received payment status update: transactionId={}, status={}",
                event.getTransactionId(), event.getStatus());

        paymentRepository.findByTransactionId(event.getTransactionId()).ifPresentOrElse(
                payment -> {
                    payment.setStatus(PaymentStatus.valueOf(event.getStatus()));
                    if (event.getFailureReason() != null) {
                        payment.setFailureReason(event.getFailureReason());
                    }
                    paymentRepository.save(payment);
                    log.info("Updated payment status: transactionId={}, newStatus={}",
                            event.getTransactionId(), event.getStatus());
                },
                () -> log.warn("Payment not found for status update: transactionId={}", event.getTransactionId())
        );
    }
}
