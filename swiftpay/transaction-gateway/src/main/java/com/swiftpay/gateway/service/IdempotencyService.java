package com.swiftpay.gateway.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;

@Service
@Slf4j
@RequiredArgsConstructor
public class IdempotencyService {

    private static final String IDEMPOTENCY_PREFIX = "idempotency:";
    private static final String BALANCE_CACHE_PREFIX = "balance:";
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final Duration BALANCE_CACHE_TTL = Duration.ofMinutes(1);

    private final RedisTemplate<String, String> redisTemplate;

    /**
     * Check if a transactionId has already been processed within the last 24 hours.
     * Returns true if the transaction is a duplicate (already seen).
     */
    public boolean isDuplicate(String transactionId) {
        String key = IDEMPOTENCY_PREFIX + transactionId;
        Boolean exists = redisTemplate.hasKey(key);
        return Boolean.TRUE.equals(exists);
    }

    /**
     * Mark a transactionId as processed in Redis with 24h TTL.
     */
    public void markProcessed(String transactionId) {
        String key = IDEMPOTENCY_PREFIX + transactionId;
        redisTemplate.opsForValue().set(key, "PROCESSED", IDEMPOTENCY_TTL);
        log.debug("Marked transactionId={} as processed (TTL=24h)", transactionId);
    }

    /**
     * Cache user balance (1 minute TTL for freshness).
     */
    public void cacheBalance(String userId, BigDecimal balance) {
        String key = BALANCE_CACHE_PREFIX + userId;
        redisTemplate.opsForValue().set(key, balance.toPlainString(), BALANCE_CACHE_TTL);
        log.debug("Cached balance for userId={}: {}", userId, balance);
    }

    /**
     * Retrieve cached balance; returns null on cache miss.
     */
    public BigDecimal getCachedBalance(String userId) {
        String key = BALANCE_CACHE_PREFIX + userId;
        String value = redisTemplate.opsForValue().get(key);
        if (value == null) {
            log.debug("Cache miss for userId={}", userId);
            return null;
        }
        return new BigDecimal(value);
    }

    /**
     * Evict the cached balance (e.g., after a transfer).
     */
    public void evictBalance(String userId) {
        redisTemplate.delete(BALANCE_CACHE_PREFIX + userId);
    }
}
