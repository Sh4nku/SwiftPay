# SwiftPay — Developer Makefile
# Usage: make <target>

.PHONY: help build test test-unit test-it docker-up docker-down docker-logs \
        clean k8s-apply k8s-delete load-test format

# ─── Default ──────────────────────────────────────────────────────────────────
help:
	@echo ""
	@echo "  SwiftPay Makefile"
	@echo "  ─────────────────────────────────────────────────────────"
	@echo "  build          Compile all modules"
	@echo "  test           Run unit tests"
	@echo "  test-it        Run integration tests (needs Docker)"
	@echo "  docker-up      Start full stack (Postgres, Redis, Kafka, Services)"
	@echo "  docker-tools   Start stack + Kafka UI"
	@echo "  docker-down    Stop and remove containers"
	@echo "  docker-logs    Tail all service logs"
	@echo "  clean          Remove build artifacts"
	@echo "  load-test      Run K6 load test (250 TPS, 1M txns)"
	@echo "  load-smoke     Quick 10s smoke run"
	@echo "  k8s-apply      Apply all K8s manifests (Minikube)"
	@echo "  k8s-delete     Delete all K8s resources"
	@echo "  health         Check health of running services"
	@echo ""

# ─── Build ────────────────────────────────────────────────────────────────────
build:
	mvn clean compile -q

package:
	mvn clean package -DskipTests -q

# ─── Test ─────────────────────────────────────────────────────────────────────
test:
	mvn test -q

test-it:
	mvn verify -P integration-test

test-coverage:
	mvn verify
	@echo "Coverage reports: target/site/jacoco/index.html"

# ─── Docker ───────────────────────────────────────────────────────────────────
docker-up:
	docker compose up -d
	@echo "Stack starting. Check health with: make health"

docker-build:
	docker compose build

docker-tools:
	docker compose --profile tools up -d

docker-down:
	docker compose down -v

docker-logs:
	docker compose logs -f transaction-gateway ledger-service

docker-restart:
	docker compose restart transaction-gateway ledger-service

# ─── Health ───────────────────────────────────────────────────────────────────
health:
	@echo "── Transaction Gateway ──────────────────────────"
	@curl -s http://localhost:8080/health | python3 -m json.tool || echo "Not reachable"
	@echo ""
	@echo "── Ledger Service ───────────────────────────────"
	@curl -s http://localhost:8081/health | python3 -m json.tool || echo "Not reachable"

# ─── Load Test ────────────────────────────────────────────────────────────────
load-test:
	k6 run --out json=load-tests/results.json load-tests/swiftpay-load-test.js

load-smoke:
	k6 run --vus 10 --duration 10s load-tests/swiftpay-load-test.js

load-pcap:
	@echo "Starting PCAP capture..."
	sudo tcpdump -i lo -w load-tests/swiftpay-load-test.pcap port 8080 &
	@echo "Running load test..."
	k6 run --out json=load-tests/results.json load-tests/swiftpay-load-test.js
	@echo "Stopping capture..."
	sudo pkill tcpdump || true
	@echo "PCAP saved to load-tests/swiftpay-load-test.pcap"

# ─── Kubernetes (Minikube) ────────────────────────────────────────────────────
k8s-apply:
	kubectl apply -f k8s/

k8s-delete:
	kubectl delete -f k8s/

k8s-status:
	kubectl get all -n swiftpay

# ─── Clean ────────────────────────────────────────────────────────────────────
clean:
	mvn clean -q
	rm -f load-tests/results.json load-tests/summary.json

# ─── Repo init ────────────────────────────────────────────────────────────────
init-repo:
	bash init-repo.sh
