package com.swiftpay.gateway.controller;

import com.swiftpay.gateway.dto.PaymentDtos;
import com.swiftpay.gateway.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/payments")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Payments", description = "SwiftPay P2P payment initiation endpoints")
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(
            summary = "Initiate a payment",
            description = "Accepts a P2P payment request. Validates sender balance, " +
                    "enforces idempotency via Redis (24h window), persists PENDING record, " +
                    "and emits a PaymentInitiated Kafka event."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Payment initiated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Sender or receiver not found"),
            @ApiResponse(responseCode = "409", description = "Duplicate transaction ID"),
            @ApiResponse(responseCode = "422", description = "Insufficient funds")
    })
    @PostMapping
    public ResponseEntity<PaymentDtos.PaymentResponse> initiatePayment(
            @Valid @RequestBody PaymentDtos.PaymentRequest request) {
        log.info("POST /v1/payments transactionId={}", request.getTransactionId());
        PaymentDtos.PaymentResponse response = paymentService.initiatePayment(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Get payment by ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment found"),
            @ApiResponse(responseCode = "404", description = "Payment not found")
    })
    @GetMapping("/{id}")
    public ResponseEntity<PaymentDtos.PaymentResponse> getPayment(
            @Parameter(description = "Payment UUID") @PathVariable UUID id) {
        return ResponseEntity.ok(paymentService.getPayment(id));
    }

    @Operation(summary = "Get payment by transaction ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment found"),
            @ApiResponse(responseCode = "404", description = "Payment not found")
    })
    @GetMapping("/by-transaction/{transactionId}")
    public ResponseEntity<PaymentDtos.PaymentResponse> getByTransactionId(
            @Parameter(description = "Idempotency / transaction ID") @PathVariable String transactionId) {
        return ResponseEntity.ok(paymentService.getPaymentByTransactionId(transactionId));
    }
}
