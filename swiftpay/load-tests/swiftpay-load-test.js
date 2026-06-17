/**
 * SwiftPay — K6 Load Test
 *
 * Target:   250 TPS sustained for ~4000 seconds (≈ 1 million transactions total)
 * Scenario: Ramp up → Sustained load → Ramp down
 *
 * Run:
 *   k6 run load-tests/swiftpay-load-test.js
 *
 * With output (recommended):
 *   k6 run --out json=load-tests/results.json load-tests/swiftpay-load-test.js
 *   k6 run --out influxdb=http://localhost:8086/k6 load-tests/swiftpay-load-test.js
 */

import http from "k6/http";
import { check, sleep } from "k6";
import { Counter, Rate, Trend } from "k6/metrics";
import { uuidv4 } from "https://jslib.k6.io/k6-utils/1.4.0/index.js";

// ─── Custom Metrics ────────────────────────────────────────────────────────────
const paymentSuccessCount   = new Counter("payments_success_total");
const paymentFailedCount    = new Counter("payments_failed_total");
const insufficientFundsRate = new Rate("insufficient_funds_rate");
const duplicateRate         = new Rate("duplicate_txn_rate");
const paymentDuration       = new Trend("payment_duration_ms", true);

// ─── Configuration ─────────────────────────────────────────────────────────────
const BASE_URL         = __ENV.BASE_URL || "http://localhost:8080";
const LEDGER_URL       = __ENV.LEDGER_URL || "http://localhost:8081";
const NUM_USERS        = 1000;   // pool of test accounts seeded in DB
const TARGET_TPS       = 250;
const RAMP_UP_SECONDS  = 60;
const SUSTAIN_SECONDS  = 3940;   // ~4000s total gives ≈ 1M txns at 250 TPS
const RAMP_DOWN_SECONDS = 30;

export const options = {
  scenarios: {
    payment_load: {
      executor: "ramping-arrival-rate",
      startRate: 10,
      timeUnit: "1s",
      preAllocatedVUs: 500,
      maxVUs: 1000,
      stages: [
        { target: TARGET_TPS,  duration: `${RAMP_UP_SECONDS}s`  },  // ramp to 250 TPS
        { target: TARGET_TPS,  duration: `${SUSTAIN_SECONDS}s`  },  // hold 250 TPS
        { target: 0,           duration: `${RAMP_DOWN_SECONDS}s` }, // cool down
      ],
    },
  },

  thresholds: {
    // 99% of payments must complete within 500ms
    http_req_duration: ["p(99)<500"],
    // Error rate must stay below 1%
    http_req_failed: ["rate<0.01"],
    // Our custom success metric
    payments_success_total: ["count>900000"],  // allow up to 10% business failures (NSF etc.)
  },

  // Persist summary as JSON for post-analysis
  summaryTrendStats: ["min", "med", "avg", "p(90)", "p(95)", "p(99)", "max"],
};

// ─── Helpers ───────────────────────────────────────────────────────────────────

/** Pick a random integer in [min, max) */
function randInt(min, max) {
  return Math.floor(Math.random() * (max - min)) + min;
}

/** Pick two distinct user IDs from the pool */
function pickSenderReceiver() {
  const senderId = `user-${String(randInt(1, NUM_USERS + 1)).padStart(4, "0")}`;
  let receiverId;
  do {
    receiverId = `user-${String(randInt(1, NUM_USERS + 1)).padStart(4, "0")}`;
  } while (receiverId === senderId);
  return { senderId, receiverId };
}

/** Random amount between 1.00 and 500.00 */
function randAmount() {
  return (Math.random() * 499 + 1).toFixed(2);
}

// ─── Setup: seed accounts once before the test ────────────────────────────────
export function setup() {
  console.log(`Seeding ${NUM_USERS} test accounts...`);
  let seeded = 0;

  for (let i = 1; i <= NUM_USERS; i++) {
    const userId = `user-${String(i).padStart(4, "0")}`;
    const res = http.post(
      `${BASE_URL}/v1/accounts`,
      JSON.stringify({
        userId,
        initialBalance: "100000.00",
        currency: "USD",
      }),
      { headers: { "Content-Type": "application/json" } }
    );
    if (res.status === 201 || res.status === 409) seeded++;
  }

  console.log(`Account seeding complete: ${seeded}/${NUM_USERS} ready`);
  return { seeded };
}

// ─── Main VU loop ──────────────────────────────────────────────────────────────
export default function () {
  const { senderId, receiverId } = pickSenderReceiver();
  const transactionId = uuidv4();
  const amount        = randAmount();

  const payload = JSON.stringify({
    transactionId,
    senderId,
    receiverId,
    amount,
    currency: "USD",
  });

  const params = {
    headers: { "Content-Type": "application/json" },
    timeout: "5s",
  };

  const start = Date.now();
  const res   = http.post(`${BASE_URL}/v1/payments`, payload, params);
  const elapsed = Date.now() - start;

  paymentDuration.add(elapsed);

  // ── Assertions ──────────────────────────────────────────────────────────────
  const isCreated     = res.status === 201;
  const isConflict    = res.status === 409;
  const isInsufficient = res.status === 422;
  const isNotFound    = res.status === 404;

  check(res, {
    "status is 2xx or expected business error": () =>
      isCreated || isConflict || isInsufficient || isNotFound,
    "response has transactionId or error field": () => {
      try {
        const body = JSON.parse(res.body);
        return body.transactionId !== undefined || body.error !== undefined;
      } catch {
        return false;
      }
    },
  });

  if (isCreated) {
    paymentSuccessCount.add(1);
  } else {
    paymentFailedCount.add(1);
    insufficientFundsRate.add(isInsufficient ? 1 : 0);
    duplicateRate.add(isConflict ? 1 : 0);
  }
}

// ─── Teardown: print summary ───────────────────────────────────────────────────
export function teardown(data) {
  console.log("=".repeat(60));
  console.log("SwiftPay Load Test Complete");
  console.log(`Accounts seeded: ${data.seeded}`);
  console.log("=".repeat(60));
}

// ─── Custom HTML summary ───────────────────────────────────────────────────────
export function handleSummary(data) {
  return {
    "load-tests/summary.json": JSON.stringify(data, null, 2),
    stdout: buildTextSummary(data),
  };
}

function buildTextSummary(data) {
  const m = data.metrics;
  const dur = m.http_req_duration?.values;
  const lines = [
    "",
    "╔══════════════════════════════════════════════════════════╗",
    "║           SwiftPay Load Test Summary                    ║",
    "╚══════════════════════════════════════════════════════════╝",
    `  Total requests    : ${m.http_reqs?.values?.count ?? "N/A"}`,
    `  Success (201)     : ${m.payments_success_total?.values?.count ?? "N/A"}`,
    `  Failed (non-201)  : ${m.payments_failed_total?.values?.count ?? "N/A"}`,
    `  Error rate        : ${((m.http_req_failed?.values?.rate ?? 0) * 100).toFixed(2)}%`,
    `  Insuf. funds rate : ${((m.insufficient_funds_rate?.values?.rate ?? 0) * 100).toFixed(2)}%`,
    "",
    "  Latency (ms):",
    `    p50  : ${dur?.["p(50)"]?.toFixed(1) ?? "N/A"}`,
    `    p90  : ${dur?.["p(90)"]?.toFixed(1) ?? "N/A"}`,
    `    p95  : ${dur?.["p(95)"]?.toFixed(1) ?? "N/A"}`,
    `    p99  : ${dur?.["p(99)"]?.toFixed(1) ?? "N/A"}`,
    `    max  : ${dur?.max?.toFixed(1) ?? "N/A"}`,
    "",
    `  Duration           : ${data.state?.testRunDurationMs ?? "N/A"} ms`,
    "═".repeat(62),
    "",
  ];
  return lines.join("\n");
}
