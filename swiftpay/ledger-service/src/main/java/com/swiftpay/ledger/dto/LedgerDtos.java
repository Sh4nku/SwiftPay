package com.swiftpay.ledger.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swiftpay.ledger.entity.EntryType;
import com.swiftpay.ledger.entity.LedgerEntryStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class LedgerDtos {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class LedgerEntryResponse {
        private UUID id;
        private String transactionId;
        private String userId;
        private EntryType entryType;
        private BigDecimal amount;
        private String currency;
        private BigDecimal balanceAfter;
        private LedgerEntryStatus status;
        private String failureReason;
        private Instant createdAt;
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
                    .status(status).error(error).message(message)
                    .timestamp(Instant.now()).build();
        }
    }
}
