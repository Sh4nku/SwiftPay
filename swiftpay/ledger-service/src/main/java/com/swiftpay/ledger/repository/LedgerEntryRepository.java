package com.swiftpay.ledger.repository;

import com.swiftpay.ledger.entity.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    Page<LedgerEntry> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);
    List<LedgerEntry> findByTransactionId(String transactionId);
    boolean existsByTransactionId(String transactionId);
}
