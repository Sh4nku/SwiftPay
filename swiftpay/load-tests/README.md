# SwiftPay Load Tests

## Prerequisites

Install [K6](https://k6.io/docs/getting-started/installation/):

```bash
# macOS
brew install k6

# Linux
sudo apt install k6

# Docker
docker pull grafana/k6
```

## Running the Load Test

### Quick smoke run (5 seconds, 10 VUs)
```bash
k6 run --vus 10 --duration 5s load-tests/swiftpay-load-test.js
```

### Full hackathon run (250 TPS → 1 million transactions)
```bash
# Ensure the stack is running first
docker compose up -d

# Run with JSON output for post-analysis
k6 run --out json=load-tests/results.json load-tests/swiftpay-load-test.js
```

### With InfluxDB + Grafana dashboard (optional)
```bash
# Start monitoring stack
docker compose -f docker-compose.monitoring.yml up -d

# Run with InfluxDB output
k6 run --out influxdb=http://localhost:8086/k6 load-tests/swiftpay-load-test.js
```

## Environment Variables

| Variable     | Default               | Description                  |
|--------------|-----------------------|------------------------------|
| `BASE_URL`   | `http://localhost:8080` | Transaction Gateway URL     |
| `LEDGER_URL` | `http://localhost:8081` | Ledger Service URL          |

```bash
BASE_URL=http://my-host:8080 k6 run load-tests/swiftpay-load-test.js
```

## Test Stages

| Stage      | Duration  | Target TPS |
|------------|-----------|------------|
| Ramp-up    | 60s       | 0 → 250    |
| Sustained  | ~3940s    | 250        |
| Ramp-down  | 30s       | 250 → 0    |
| **Total**  | **~67m**  | **~1M txns** |

## Thresholds

| Metric               | Threshold            |
|----------------------|----------------------|
| `http_req_duration`  | p99 < 500ms          |
| `http_req_failed`    | rate < 1%            |
| `payments_success`   | count > 900,000      |

## Results

After the run, results are saved to:
- `load-tests/results.json` — raw K6 metrics
- `load-tests/summary.json` — human-readable summary
- stdout — printed summary table

## Capturing PCAP Trace

To capture a PCAP trace during the load test (as required by the hackathon):

```bash
# In terminal 1 — start packet capture on loopback targeting port 8080
sudo tcpdump -i lo -w load-tests/swiftpay-load-test.pcap port 8080 &
TCPDUMP_PID=$!

# In terminal 2 — run the load test
k6 run --out json=load-tests/results.json load-tests/swiftpay-load-test.js

# Stop capture
sudo kill $TCPDUMP_PID
echo "PCAP saved to load-tests/swiftpay-load-test.pcap"
```

> **Note:** On macOS use `-i lo0` instead of `-i lo`.
> For Docker-based services, capture on the Docker bridge interface (`docker0` on Linux).
