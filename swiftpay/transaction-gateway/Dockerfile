# ─── Stage 1: Build ───────────────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-21 AS builder

WORKDIR /build

# Copy parent pom first for layer caching
COPY pom.xml ./pom.xml
COPY transaction-gateway/pom.xml ./transaction-gateway/pom.xml
COPY ledger-service/pom.xml ./ledger-service/pom.xml

# Download dependencies (cached layer)
RUN mvn dependency:go-offline -pl transaction-gateway -am -q

# Copy source and build
COPY transaction-gateway/src ./transaction-gateway/src

RUN mvn clean package -pl transaction-gateway -am -DskipTests -q

# ─── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM eclipse-temurin:21-jre-jammy AS runtime

WORKDIR /app

# Non-root user for security
RUN addgroup --system swiftpay && adduser --system --ingroup swiftpay swiftpay
USER swiftpay

COPY --from=builder /build/transaction-gateway/target/transaction-gateway-*.jar app.jar

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/health || exit 1

ENTRYPOINT ["java", \
    "-XX:+UseContainerSupport", \
    "-XX:MaxRAMPercentage=75.0", \
    "-XX:+UseG1GC", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-jar", "app.jar"]
