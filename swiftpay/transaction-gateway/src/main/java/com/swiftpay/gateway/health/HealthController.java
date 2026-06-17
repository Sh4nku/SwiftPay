package com.swiftpay.gateway.health;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/health")
@RequiredArgsConstructor
@Tag(name = "Health", description = "Service health and readiness checks")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final RedisTemplate<String, String> redisTemplate;

    @Operation(summary = "Health check", description = "Returns the health status of the service and its dependencies")
    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("service", "transaction-gateway");
        status.put("timestamp", Instant.now());

        boolean dbOk = checkDatabase();
        boolean redisOk = checkRedis();

        status.put("database", dbOk ? "UP" : "DOWN");
        status.put("redis", redisOk ? "UP" : "DOWN");
        status.put("status", (dbOk && redisOk) ? "UP" : "DEGRADED");

        int httpStatus = (dbOk && redisOk) ? 200 : 503;
        return ResponseEntity.status(httpStatus).body(status);
    }

    private boolean checkDatabase() {
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean checkRedis() {
        try {
            redisTemplate.getConnectionFactory().getConnection().ping();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
