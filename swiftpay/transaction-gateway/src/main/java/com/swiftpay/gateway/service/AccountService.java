package com.swiftpay.gateway.service;

import com.swiftpay.gateway.dto.AccountDtos;
import com.swiftpay.gateway.entity.Account;
import com.swiftpay.gateway.exception.AccountAlreadyExistsException;
import com.swiftpay.gateway.exception.UserNotFoundException;
import com.swiftpay.gateway.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final IdempotencyService idempotencyService;

    @Transactional
    public AccountDtos.AccountResponse createAccount(AccountDtos.CreateAccountRequest request) {
        if (accountRepository.existsById(request.getUserId())) {
            throw new AccountAlreadyExistsException(
                    "Account already exists for userId: " + request.getUserId());
        }

        Account account = Account.builder()
                .userId(request.getUserId())
                .balance(request.getInitialBalance())
                .currency(request.getCurrency().toUpperCase())
                .build();

        account = accountRepository.save(account);
        log.info("Account created: userId={}, balance={}", account.getUserId(), account.getBalance());

        // Warm the cache immediately
        idempotencyService.cacheBalance(account.getUserId(), account.getBalance());

        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public AccountDtos.BalanceResponse getBalance(String userId) {
        // Try Redis cache first
        BigDecimal cached = idempotencyService.getCachedBalance(userId);
        if (cached != null) {
            log.debug("Balance cache hit: userId={}", userId);
            return AccountDtos.BalanceResponse.builder()
                    .userId(userId)
                    .balance(cached)
                    .currency("USD") // currency from cache not stored — return from DB below if needed
                    .fromCache(true)
                    .asOf(Instant.now())
                    .build();
        }

        // Fall back to DB
        Account account = accountRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("Account not found: " + userId));

        idempotencyService.cacheBalance(userId, account.getBalance());

        return AccountDtos.BalanceResponse.builder()
                .userId(userId)
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .fromCache(false)
                .asOf(Instant.now())
                .build();
    }

    @Transactional(readOnly = true)
    public AccountDtos.AccountResponse getAccount(String userId) {
        return accountRepository.findById(userId)
                .map(this::toResponse)
                .orElseThrow(() -> new UserNotFoundException("Account not found: " + userId));
    }

    private AccountDtos.AccountResponse toResponse(Account account) {
        return AccountDtos.AccountResponse.builder()
                .userId(account.getUserId())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .updatedAt(account.getUpdatedAt())
                .build();
    }
}
