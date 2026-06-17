#!/usr/bin/env bash
# ─────────────────────────────────────────────────────────────────────────────
# SwiftPay — GitHub Repo Bootstrap Script
# Run this once from the swiftpay/ root directory.
#
# Prerequisites:
#   - Git installed
#   - GitHub CLI (gh) installed and authenticated   → brew install gh && gh auth login
#   OR just push manually as shown in the fallback steps.
# ─────────────────────────────────────────────────────────────────────────────

set -euo pipefail

REPO_NAME="SwiftPay"
GITHUB_USER="Sh4nku"
REMOTE="https://github.com/${GITHUB_USER}/${REPO_NAME}.git"

echo "▶ Initialising git..."
git init
git add .
git commit -m "feat: initial SwiftPay hackathon scaffold

- Service A: Transaction Gateway (REST, Redis idempotency, Kafka producer)
- Service B: Ledger Service (Kafka consumer, atomic debit/credit, reporting)
- docker-compose.yml: full ecosystem (Postgres, Redis, Kafka KRaft, both services)
- GitHub Actions CI/CD: compile → test → Docker build → smoke test
- Flyway migrations, Swagger/OpenAPI, health endpoints
- Unit tests: PaymentService, IdempotencyService, LedgerProcessor"

echo ""
echo "▶ Creating GitHub repository ${GITHUB_USER}/${REPO_NAME}..."

# Option A — using GitHub CLI
if command -v gh &>/dev/null; then
  gh repo create "${GITHUB_USER}/${REPO_NAME}" \
    --public \
    --description "SwiftPay Real-Time Payment Ledger — Java 21, Spring Boot, Kafka, Redis, PostgreSQL" \
    --push \
    --source .
  echo "✅ Repository created and pushed via GitHub CLI."
else
  # Option B — manual push
  echo ""
  echo "GitHub CLI not found. Create the repo manually at:"
  echo "  https://github.com/new  →  name: ${REPO_NAME}"
  echo ""
  echo "Then run:"
  echo "  git remote add origin ${REMOTE}"
  echo "  git branch -M main"
  echo "  git push -u origin main"
fi

echo ""
echo "────────────────────────────────────────────────"
echo "  Transaction Gateway:  http://localhost:8080"
echo "  Swagger UI (GW):      http://localhost:8080/swagger-ui.html"
echo "  Ledger Service:       http://localhost:8081"
echo "  Swagger UI (Ledger):  http://localhost:8081/swagger-ui.html"
echo "  Kafka UI:             http://localhost:9000  (--profile tools)"
echo "────────────────────────────────────────────────"
