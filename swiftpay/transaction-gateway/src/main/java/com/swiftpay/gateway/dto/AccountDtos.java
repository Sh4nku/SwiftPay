package com.swiftpay.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

public class AccountDtos {

    @Schema(description = "Request payload to create a new account")
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateAccountRequest {

        @Schema(description = "Unique user identifier", example = "user-001")
        @NotBlank(message = "userId is required")
        @Size(max = 100, message = "userId must not exceed 100 characters")
        private String userId;

        @Schema(description = "Opening balance", example = "1000.00")
        @NotNull(message = "initialBalance is required")
        @DecimalMin(value = "0.00", message = "initialBalance must be >= 0")
        @Digits(integer = 15, fraction = 4)
        private BigDecimal initialBalance;

        @Schema(description = "ISO 4217 currency code", example = "USD")
        @NotBlank(message = "currency is required")
        @Size(min = 3, max = 3, message = "currency must be exactly 3 characters")
        private String currency;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AccountResponse {
        private String userId;
        private BigDecimal balance;
        private String currency;
        private Instant updatedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BalanceResponse {
        private String userId;
        private BigDecimal balance;
        private String currency;
        private boolean fromCache;
        private Instant asOf;
    }
}
