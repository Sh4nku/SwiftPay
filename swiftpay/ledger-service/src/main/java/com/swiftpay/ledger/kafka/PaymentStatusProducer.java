package com.swiftpay.ledger.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentStatusProducer {

    @Value("${swiftpay.kafka.topics.payment-status}")
    private String paymentStatusTopic;

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public void publishStatusUpdate(PaymentEvents.PaymentStatusUpdate event) {
        kafkaTemplate.send(paymentStatusTopic, event.getTransactionId(), event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish PaymentStatusUpdate: transactionId={}, error={}",
                                event.getTransactionId(), ex.getMessage());
                    } else {
                        log.info("Published PaymentStatusUpdate: transactionId={}, status={}",
                                event.getTransactionId(), event.getStatus());
                    }
                });
    }
}
