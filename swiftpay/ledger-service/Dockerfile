# ─── Stage 1: Build ───────────────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-21 AS builder

WORKDIR /build

COPY pom.xml ./pom.xml
COPY transaction-gateway/pom.xml ./transaction-gateway/pom.xml
COPY ledger-service/pom.xml ./ledger-service/pom.xml

RUN mvn dependency:go-offline -pl ledger-service -am -q

COPY ledger-service/src ./ledger-service/src

RUN mvn clean package -pl ledger-service -am -DskipTests -q

# ─── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM eclipse-temurin:21-jre-jammy AS runtime

WORKDIR /app

RUN addgroup --system swiftpay && adduser --system --ingroup swiftpay swiftpay
USER swiftpay

COPY --from=builder /build/ledger-service/target/ledger-service-*.jar app.jar

EXPOSE 8081

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8081/health || exit 1

ENTRYPOINT ["java", \
    "-XX:+UseContainerSupport", \
    "-XX:MaxRAMPercentage=75.0", \
    "-XX:+UseG1GC", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-jar", "app.jar"]
