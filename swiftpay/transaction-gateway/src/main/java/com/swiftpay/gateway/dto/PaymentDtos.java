package com.swiftpay.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swiftpay.gateway.entity.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class PaymentDtos {

    @Schema(description = "Payment request payload")
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentRequest {

        @Schema(description = "Idempotency key - unique per transaction within 24h", example = "txn-uuid-001")
        @NotBlank(message = "transaction_id is required")
        @Size(max = 100, message = "transaction_id must not exceed 100 characters")
        private String transactionId;

        @Schema(description = "Sender user ID", example = "user-001")
        @NotBlank(message = "sender_id is required")
        private String senderId;

        @Schema(description = "Receiver user ID", example = "user-002")
        @NotBlank(message = "receiver_id is required")
        private String receiverId;

        @Schema(description = "Amount to transfer", example = "250.00")
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than 0")
        @Digits(integer = 15, fraction = 4, message = "invalid amount format")
        private BigDecimal amount;

        @Schema(description = "ISO 4217 currency code", example = "USD")
        @NotBlank(message = "currency is required")
        @Size(min = 3, max = 3, message = "currency must be 3 characters (ISO 4217)")
        private String currency;
    }

    @Schema(description = "Payment response payload")
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PaymentResponse {
        private UUID id;
        private String transactionId;
        private String senderId;
        private String receiverId;
        private BigDecimal amount;
        private String currency;
        private PaymentStatus status;
        private String failureReason;
        private Instant createdAt;
        private Instant updatedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ErrorResponse {
        private int status;
        private String error;
        private String message;
        private Instant timestamp;

        public static ErrorResponse of(int status, String error, String message) {
            return ErrorResponse.builder()
                    .status(status)
                    .error(error)
                    .message(message)
                    .timestamp(Instant.now())
                    .build();
        }
    }
}
