package com.swiftpay.gateway.controller;

import com.swiftpay.gateway.dto.AccountDtos;
import com.swiftpay.gateway.service.AccountService;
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

@RestController
@RequestMapping("/v1/accounts")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Accounts", description = "Account creation and balance management")
public class AccountController {

    private final AccountService accountService;

    @Operation(summary = "Create a new account",
               description = "Creates a new user account with an initial balance. Idempotent on userId.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Account already exists")
    })
    @PostMapping
    public ResponseEntity<AccountDtos.AccountResponse> createAccount(
            @Valid @RequestBody AccountDtos.CreateAccountRequest request) {
        log.info("POST /v1/accounts userId={}", request.getUserId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accountService.createAccount(request));
    }

    @Operation(summary = "Get account balance",
               description = "Returns the current balance for a given user. Checks Redis cache first.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Balance returned"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    @GetMapping("/{userId}/balance")
    public ResponseEntity<AccountDtos.BalanceResponse> getBalance(
            @Parameter(description = "User ID") @PathVariable String userId) {
        return ResponseEntity.ok(accountService.getBalance(userId));
    }

    @Operation(summary = "Get account details")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account found"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    @GetMapping("/{userId}")
    public ResponseEntity<AccountDtos.AccountResponse> getAccount(
            @Parameter(description = "User ID") @PathVariable String userId) {
        return ResponseEntity.ok(accountService.getAccount(userId));
    }
}
