package com.swiftpay.gateway.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    @InjectMocks
    private IdempotencyService idempotencyService;

    @BeforeEach
    void setup() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
    }

    @Test
    @DisplayName("isDuplicate returns false when key does not exist")
    void isDuplicate_keyMissing_returnsFalse() {
        when(redisTemplate.hasKey("idempotency:txn-001")).thenReturn(false);
        assertThat(idempotencyService.isDuplicate("txn-001")).isFalse();
    }

    @Test
    @DisplayName("isDuplicate returns true when key exists")
    void isDuplicate_keyPresent_returnsTrue() {
        when(redisTemplate.hasKey("idempotency:txn-001")).thenReturn(true);
        assertThat(idempotencyService.isDuplicate("txn-001")).isTrue();
    }

    @Test
    @DisplayName("markProcessed sets key with 24h TTL")
    void markProcessed_setsKeyWithTTL() {
        idempotencyService.markProcessed("txn-001");
        verify(valueOps).set(eq("idempotency:txn-001"), eq("PROCESSED"), eq(Duration.ofHours(24)));
    }

    @Test
    @DisplayName("getCachedBalance returns null on cache miss")
    void getCachedBalance_cacheMiss_returnsNull() {
        when(valueOps.get("balance:user-001")).thenReturn(null);
        assertThat(idempotencyService.getCachedBalance("user-001")).isNull();
    }

    @Test
    @DisplayName("getCachedBalance returns parsed BigDecimal on cache hit")
    void getCachedBalance_cacheHit_returnsParsedValue() {
        when(valueOps.get("balance:user-001")).thenReturn("12345.50");
        assertThat(idempotencyService.getCachedBalance("user-001"))
                .isEqualByComparingTo(new BigDecimal("12345.50"));
    }

    @Test
    @DisplayName("cacheBalance stores value with 1-minute TTL")
    void cacheBalance_storesWithTTL() {
        idempotencyService.cacheBalance("user-001", new BigDecimal("5000.00"));
        verify(valueOps).set(eq("balance:user-001"), eq("5000.00"), eq(Duration.ofMinutes(1)));
    }
}
