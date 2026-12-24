import http from "k6/http";
import { check, sleep } from "k6";

const BASE_URL = __ENV.BASE_URL || "http://localhost:8080";

export const options = {
  stages: [
    { duration: "10s", target: 10 }, // warm-up / ramp-up
    { duration: "20s", target: 30 }, // ramp to peak
    { duration: "30s", target: 30 }, // steady load
    { duration: "10s", target: 0 },  // ramp-down
  ],
  thresholds: {
    http_req_failed: ["rate<0.01"],
    http_req_duration: ["p(95)<200"],
  },
};

const payloads = [
  JSON.stringify({
    quantity: 120,
    unitPrice: 833.333333,
    customerTier: "STANDARD",
    couponCode: "SAVE2000",
  }),
  JSON.stringify({
    quantity: 120,
    unitPrice: 833.333333,
    customerTier: "VIP",
    couponCode: "SAVE2000",
  }),
  JSON.stringify({
    quantity: 80,
    unitPrice: 250.0,
    customerTier: "STANDARD",
    couponCode: null,
  }),
];

const params = {
  headers: { "Content-Type": "application/json" },
};

export default function () {
  const payload = payloads[__ITER % payloads.length];
  const res = http.post(`${BASE_URL}/api/pricing/calculate`, payload, params);

  check(res, {
    "status is 200": (r) => r.status === 200,
    "has finalPayableAmount": (r) => {
      try {
        return r.json("finalPayableAmount") !== undefined;
      } catch (_e) {
        return false;
      }
    },
  });

  sleep(0.1);
}

export function handleSummary(data) {
  const duration = data.metrics.http_req_duration ? data.metrics.http_req_duration.values : {};
  const reqs = data.metrics.http_reqs ? data.metrics.http_reqs.values : {};
  const failed = data.metrics.http_req_failed ? data.metrics.http_req_failed.values : {};

  const p95 = duration["p(95)"] !== undefined ? duration["p(95)"].toFixed(2) : "N/A";
  const rps = reqs.rate !== undefined ? reqs.rate.toFixed(2) : "N/A";
  const errPct = failed.rate !== undefined ? (failed.rate * 100).toFixed(2) : "N/A";

  const summary = [
    "",
    "=== PriceMatrix k6 /api/pricing/calculate Summary ===",
    `Requests/sec : ${rps}`,
    `p95 latency  : ${p95} ms`,
    `Error rate   : ${errPct}%`,
    `Total reqs   : ${reqs.count !== undefined ? reqs.count : "N/A"}`,
    "=====================================================",
    "",
  ].join("\n");

  return { stdout: summary };
}
