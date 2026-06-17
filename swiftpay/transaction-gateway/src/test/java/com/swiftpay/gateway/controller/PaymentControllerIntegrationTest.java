package com.swiftpay.gateway.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swiftpay.gateway.dto.PaymentDtos;
import com.swiftpay.gateway.entity.Account;
import com.swiftpay.gateway.repository.AccountRepository;
import com.swiftpay.gateway.repository.PaymentRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PaymentControllerIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("swiftpay_test")
            .withUsername("swiftpay")
            .withPassword("swiftpay");

    @Container
    static KafkaContainer kafka = new KafkaContainer(
            DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    @SuppressWarnings("resource")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired AccountRepository accountRepository;
    @Autowired PaymentRepository paymentRepository;

    @BeforeEach
    void seedAccounts() {
        accountRepository.save(Account.builder()
                .userId("it-user-001").balance(new BigDecimal("5000.00")).currency("USD").build());
        accountRepository.save(Account.builder()
                .userId("it-user-002").balance(new BigDecimal("1000.00")).currency("USD").build());
        accountRepository.save(Account.builder()
                .userId("it-user-broke").balance(new BigDecimal("10.00")).currency("USD").build());
    }

    @AfterEach
    void cleanup() {
        paymentRepository.deleteAll();
        accountRepository.deleteAll();
    }

    // ── Happy Path ───────────────────────────────────────────────────────────

    @Test
    @Order(1)
    @DisplayName("POST /v1/payments → 201 PENDING for valid request")
    void initiatePayment_returnsCreated() throws Exception {
        var request = PaymentDtos.PaymentRequest.builder()
                .transactionId("it-txn-001")
                .senderId("it-user-001")
                .receiverId("it-user-002")
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .build();

        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value("it-txn-001"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.id").isNotEmpty());
    }

    // ── Idempotency ──────────────────────────────────────────────────────────

    @Test
    @Order(2)
    @DisplayName("Duplicate transactionId → 409 Conflict")
    void initiatePayment_duplicate_returns409() throws Exception {
        var request = PaymentDtos.PaymentRequest.builder()
                .transactionId("it-txn-dup")
                .senderId("it-user-001")
                .receiverId("it-user-002")
                .amount(new BigDecimal("50.00"))
                .currency("USD")
                .build();

        // First request — should succeed
        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        // Second request — should be rejected
        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DUPLICATE_TRANSACTION"));
    }

    // ── Insufficient Funds ───────────────────────────────────────────────────

    @Test
    @Order(3)
    @DisplayName("Insufficient funds → 422 Unprocessable Entity")
    void initiatePayment_insufficientFunds_returns422() throws Exception {
        var request = PaymentDtos.PaymentRequest.builder()
                .transactionId("it-txn-broke")
                .senderId("it-user-broke") // only 10.00
                .receiverId("it-user-002")
                .amount(new BigDecimal("500.00"))
                .currency("USD")
                .build();

        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("INSUFFICIENT_FUNDS"));
    }

    // ── Validation ───────────────────────────────────────────────────────────

    @Test
    @Order(4)
    @DisplayName("Missing required fields → 400 Bad Request")
    void initiatePayment_missingFields_returns400() throws Exception {
        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @Order(5)
    @DisplayName("Zero amount → 400 Bad Request")
    void initiatePayment_zeroAmount_returns400() throws Exception {
        var request = PaymentDtos.PaymentRequest.builder()
                .transactionId("it-txn-zero")
                .senderId("it-user-001")
                .receiverId("it-user-002")
                .amount(BigDecimal.ZERO)
                .currency("USD")
                .build();

        mockMvc.perform(post("/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    // ── GET endpoints ────────────────────────────────────────────────────────

    @Test
    @Order(6)
    @DisplayName("GET /v1/payments/{id} → 404 for unknown ID")
    void getPayment_notFound_returns404() throws Exception {
        mockMvc.perform(get("/v1/payments/00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound());
    }

    // ── Health ───────────────────────────────────────────────────────────────

    @Test
    @Order(7)
    @DisplayName("GET /health → 200 with UP status")
    void health_returns200() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));
    }
}
