package com.swiftpay.ledger.service;

import com.swiftpay.ledger.dto.LedgerDtos;
import com.swiftpay.ledger.entity.LedgerEntry;
import com.swiftpay.ledger.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class TransactionHistoryService {

    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional(readOnly = true)
    public Page<LedgerDtos.LedgerEntryResponse> getTransactionHistory(
            String userId, int page, int size) {

        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        return ledgerEntryRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(this::toResponse);
    }

    private LedgerDtos.LedgerEntryResponse toResponse(LedgerEntry entry) {
        return LedgerDtos.LedgerEntryResponse.builder()
                .id(entry.getId())
                .transactionId(entry.getTransactionId())
                .userId(entry.getUserId())
                .entryType(entry.getEntryType())
                .amount(entry.getAmount())
                .currency(entry.getCurrency())
                .balanceAfter(entry.getBalanceAfter())
                .status(entry.getStatus())
                .failureReason(entry.getFailureReason())
                .createdAt(entry.getCreatedAt())
                .build();
    }
}
