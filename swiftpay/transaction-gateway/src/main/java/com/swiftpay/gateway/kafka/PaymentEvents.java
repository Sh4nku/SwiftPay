package com.swiftpay.gateway.kafka;

import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

public class PaymentEvents {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentInitiated {
        private String transactionId;
        private String senderId;
        private String receiverId;
        private BigDecimal amount;
        private String currency;
        private Instant initiatedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentStatusUpdate {
        private String transactionId;
        private String status; // COMPLETED or FAILED
        private String failureReason;
        private Instant processedAt;
    }
}
