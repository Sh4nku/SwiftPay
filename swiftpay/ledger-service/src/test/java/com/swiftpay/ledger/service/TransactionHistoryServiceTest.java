package com.swiftpay.ledger.service;

import com.swiftpay.ledger.entity.EntryType;
import com.swiftpay.ledger.entity.LedgerEntry;
import com.swiftpay.ledger.entity.LedgerEntryStatus;
import com.swiftpay.ledger.repository.LedgerEntryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionHistoryServiceTest {

    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @InjectMocks private TransactionHistoryService historyService;

    @Test
    @DisplayName("getTransactionHistory — returns mapped page for known user")
    void getTransactionHistory_returnsMappedPage() {
        LedgerEntry entry = LedgerEntry.builder()
                .id(UUID.randomUUID())
                .transactionId("txn-001")
                .userId("user-001")
                .entryType(EntryType.DEBIT)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .balanceAfter(new BigDecimal("900.00"))
                .status(LedgerEntryStatus.COMPLETED)
                .createdAt(Instant.now())
                .build();

        var page = new PageImpl<>(List.of(entry), PageRequest.of(0, 20), 1);
        when(ledgerEntryRepository.findByUserIdOrderByCreatedAtDesc(eq("user-001"), any(Pageable.class)))
                .thenReturn(page);

        var result = historyService.getTransactionHistory("user-001", 0, 20);

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent().get(0).getTransactionId()).isEqualTo("txn-001");
        assertThat(result.getContent().get(0).getEntryType()).isEqualTo(EntryType.DEBIT);
        assertThat(result.getContent().get(0).getBalanceAfter()).isEqualByComparingTo("900.00");
    }

    @Test
    @DisplayName("getTransactionHistory — page size capped at 100")
    void getTransactionHistory_capsSizeAt100() {
        var page = new PageImpl<LedgerEntry>(List.of(), PageRequest.of(0, 100), 0);
        when(ledgerEntryRepository.findByUserIdOrderByCreatedAtDesc(any(), any())).thenReturn(page);

        historyService.getTransactionHistory("user-001", 0, 9999); // oversized request

        // Verify actual pageable passed to repo has size <= 100
        var captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(ledgerEntryRepository).findByUserIdOrderByCreatedAtDesc(any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName("getTransactionHistory — empty result for unknown user")
    void getTransactionHistory_emptyForUnknownUser() {
        var emptyPage = new PageImpl<LedgerEntry>(List.of(), PageRequest.of(0, 20), 0);
        when(ledgerEntryRepository.findByUserIdOrderByCreatedAtDesc(eq("ghost"), any()))
                .thenReturn(emptyPage);

        var result = historyService.getTransactionHistory("ghost", 0, 20);
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getContent()).isEmpty();
    }
}
