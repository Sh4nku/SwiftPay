package com.swiftpay.gateway.service;

import com.swiftpay.gateway.dto.AccountDtos;
import com.swiftpay.gateway.entity.Account;
import com.swiftpay.gateway.exception.AccountAlreadyExistsException;
import com.swiftpay.gateway.exception.UserNotFoundException;
import com.swiftpay.gateway.repository.AccountRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock private AccountRepository accountRepository;
    @Mock private IdempotencyService idempotencyService;

    @InjectMocks private AccountService accountService;

    // ── createAccount ────────────────────────────────────────────────────────

    @Test
    @DisplayName("createAccount — saves and returns new account, warms Redis cache")
    void createAccount_success() {
        var request = AccountDtos.CreateAccountRequest.builder()
                .userId("user-new")
                .initialBalance(new BigDecimal("5000.00"))
                .currency("usd")  // should be uppercased
                .build();

        when(accountRepository.existsById("user-new")).thenReturn(false);

        Account saved = Account.builder()
                .userId("user-new")
                .balance(new BigDecimal("5000.00"))
                .currency("USD")
                .build();
        when(accountRepository.save(any())).thenReturn(saved);

        var response = accountService.createAccount(request);

        assertThat(response.getUserId()).isEqualTo("user-new");
        assertThat(response.getBalance()).isEqualByComparingTo("5000.00");
        assertThat(response.getCurrency()).isEqualTo("USD");

        // verify currency was uppercased before save
        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(captor.capture());
        assertThat(captor.getValue().getCurrency()).isEqualTo("USD");

        // verify cache was warmed
        verify(idempotencyService).cacheBalance("user-new", new BigDecimal("5000.00"));
    }

    @Test
    @DisplayName("createAccount — duplicate userId throws AccountAlreadyExistsException")
    void createAccount_duplicate_throws() {
        when(accountRepository.existsById("user-exists")).thenReturn(true);

        var request = AccountDtos.CreateAccountRequest.builder()
                .userId("user-exists")
                .initialBalance(BigDecimal.TEN)
                .currency("USD")
                .build();

        assertThatThrownBy(() -> accountService.createAccount(request))
                .isInstanceOf(AccountAlreadyExistsException.class)
                .hasMessageContaining("user-exists");

        verify(accountRepository, never()).save(any());
    }

    // ── getBalance ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("getBalance — cache hit returns fromCache=true without DB call")
    void getBalance_cacheHit() {
        when(idempotencyService.getCachedBalance("user-001"))
                .thenReturn(new BigDecimal("1234.56"));

        var response = accountService.getBalance("user-001");

        assertThat(response.getBalance()).isEqualByComparingTo("1234.56");
        assertThat(response.isFromCache()).isTrue();
        verify(accountRepository, never()).findById(any());
    }

    @Test
    @DisplayName("getBalance — cache miss falls back to DB, then caches result")
    void getBalance_cacheMiss_queriesDb() {
        when(idempotencyService.getCachedBalance("user-001")).thenReturn(null);

        Account account = Account.builder()
                .userId("user-001")
                .balance(new BigDecimal("9000.00"))
                .currency("USD")
                .build();
        when(accountRepository.findById("user-001")).thenReturn(Optional.of(account));

        var response = accountService.getBalance("user-001");

        assertThat(response.getBalance()).isEqualByComparingTo("9000.00");
        assertThat(response.isFromCache()).isFalse();
        verify(idempotencyService).cacheBalance("user-001", new BigDecimal("9000.00"));
    }

    @Test
    @DisplayName("getBalance — unknown user throws UserNotFoundException")
    void getBalance_userNotFound_throws() {
        when(idempotencyService.getCachedBalance("ghost")).thenReturn(null);
        when(accountRepository.findById("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getBalance("ghost"))
                .isInstanceOf(UserNotFoundException.class);
    }

    // ── getAccount ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("getAccount — returns account response for known user")
    void getAccount_success() {
        Account account = Account.builder()
                .userId("user-001")
                .balance(new BigDecimal("500.00"))
                .currency("USD")
                .build();
        when(accountRepository.findById("user-001")).thenReturn(Optional.of(account));

        var response = accountService.getAccount("user-001");
        assertThat(response.getUserId()).isEqualTo("user-001");
    }

    @Test
    @DisplayName("getAccount — unknown user throws UserNotFoundException")
    void getAccount_notFound_throws() {
        when(accountRepository.findById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> accountService.getAccount("missing"))
                .isInstanceOf(UserNotFoundException.class);
    }
}
