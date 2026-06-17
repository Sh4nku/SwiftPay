package com.swiftpay.ledger.controller;

import com.swiftpay.ledger.dto.LedgerDtos;
import com.swiftpay.ledger.service.TransactionHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/ledger")
@RequiredArgsConstructor
@Tag(name = "Ledger", description = "Transaction history and reporting endpoints")
public class LedgerController {

    private final TransactionHistoryService historyService;

    @Operation(
            summary = "Get transaction history for a user",
            description = "Returns a paginated list of ledger entries (DEBIT/CREDIT) for a given user, " +
                    "sorted by creation time descending."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "History returned successfully"),
            @ApiResponse(responseCode = "404", description = "User not found")
    })
    @GetMapping("/transactions/{userId}")
    public ResponseEntity<Page<LedgerDtos.LedgerEntryResponse>> getTransactionHistory(
            @Parameter(description = "User ID") @PathVariable String userId,
            @Parameter(description = "Page number (0-indexed)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (max 100)")   @RequestParam(defaultValue = "20") int size) {

        return ResponseEntity.ok(historyService.getTransactionHistory(userId, page, size));
    }
}
