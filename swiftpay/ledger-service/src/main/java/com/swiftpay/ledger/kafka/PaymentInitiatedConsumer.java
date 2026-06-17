package com.swiftpay.ledger.kafka;

import com.swiftpay.ledger.service.LedgerProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentInitiatedConsumer {

    private final LedgerProcessor ledgerProcessor;

    /**
     * Consumes PaymentInitiated events from the Gateway.
     * Retries up to 3 times with exponential back-off on transient failures.
     * Unrecoverable messages land on the DLT (dead-letter topic).
     */
    @RetryableTopic(
            attempts = "3",
            backoff = @Backoff(delay = 1000, multiplier = 2.0, maxDelay = 10000),
            dltTopicSuffix = "-dlt",
            retryTopicSuffix = "-retry"
    )
    @KafkaListener(
            topics = "${swiftpay.kafka.topics.payment-initiated}",
            groupId = "${spring.kafka.consumer.group-id}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentInitiated(
            PaymentEvents.PaymentInitiated event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {

        log.info("Received PaymentInitiated: transactionId={}, partition={}, offset={}",
                event.getTransactionId(), partition, offset);

        ledgerProcessor.processPayment(event);
    }

    /**
     * DLT handler — logs dead-lettered events for alerting / manual replay.
     */
    @KafkaListener(
            topics = "${swiftpay.kafka.topics.payment-initiated}-dlt",
            groupId = "${spring.kafka.consumer.group-id}-dlt"
    )
    public void onDeadLetter(PaymentEvents.PaymentInitiated event) {
        log.error("DEAD-LETTER: PaymentInitiated could not be processed after all retries: transactionId={}",
                event.getTransactionId());
        // In production: alert PagerDuty / write to incident table
    }
}
