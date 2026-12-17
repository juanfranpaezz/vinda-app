// =============================================================================
// load-test-baseline.js -- VINDA k6 baseline load test
// =============================================================================
//
// Purpose: establish a baseline of latency + error rate for the public-facing
// surface of vinda.app. Run before/after VPS upgrades, infra changes, or
// before opening to a new batch of beta users.
//
// USAGE:
//   # Smoke (quick sanity, ~5-10s):
//   k6 run --env MODE=smoke scripts/load-test-baseline.js
//
//   # Baseline (default, 60s @ 50 RPS target):
//   k6 run scripts/load-test-baseline.js
//
//   # Stress (push until something breaks):
//   k6 run --env MODE=stress scripts/load-test-baseline.js
//
//   # Without local install (Docker):
//   docker run --rm -i grafana/k6 run - <scripts/load-test-baseline.js
//
//   # Custom target host:
//   k6 run --env BASE_URL=https://staging.vinda.app scripts/load-test-baseline.js
//
// EXIT CRITERIA (defines pass/fail):
//   - http_req_duration p95 < 1000ms
//   - http_req_failed rate < 1%
// If either fails, k6 exits non-zero -- treat as VPS upgrade signal.
// =============================================================================

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'https://vinda.app';
const MODE = __ENV.MODE || 'baseline';

// Per-endpoint trends so the report shows which path is slow rather than a single avg.
const landingLatency = new Trend('landing_latency_ms', true);
const healthLatency = new Trend('health_latency_ms', true);
const businessLatency = new Trend('business_latency_ms', true);
const errorRate = new Rate('errors');

// Three load profiles -- pick the one that matches the question being asked.
// "smoke": is the test plumbing alive?  -- 10 VU, 5s
// "baseline": what is normal?           -- ramp to 50 VU, hold 60s
// "stress": where does it break?        -- ramp to 200 VU, hold 60s
const SCENARIOS = {
  smoke: {
    executor: 'constant-vus',
    vus: 10,
    duration: '5s',
  },
  baseline: {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '15s', target: 50 },  // ramp up
      { duration: '60s', target: 50 },  // hold steady
      { duration: '10s', target: 0 },   // ramp down
    ],
    gracefulRampDown: '10s',
  },
  stress: {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '30s', target: 100 },
      { duration: '30s', target: 200 },
      { duration: '60s', target: 200 },
      { duration: '15s', target: 0 },
    ],
    gracefulRampDown: '15s',
  },
};

export const options = {
  scenarios: { default: SCENARIOS[MODE] || SCENARIOS.baseline },
  thresholds: {
    // Pass/fail gates -- aligned with VPS-upgrade trigger in MI-2.
    http_req_failed: ['rate<0.01'],          // <1% errors
    http_req_duration: ['p(95)<1000'],       // p95 under 1s
    'errors': ['rate<0.01'],
  },
  // Don't pollute prod logs with k6 default UA -- identify ourselves.
  userAgent: 'VINDA-k6-loadtest/1.0',
};

export default function () {
  // 1. Landing page -- exercises Caddy + frontend container + static assets.
  // This is the most user-facing path; if this is slow, every visitor feels it.
  let res = http.get(`${BASE_URL}/`, { tags: { endpoint: 'landing' } });
  landingLatency.add(res.timings.duration);
  errorRate.add(res.status >= 400);
  check(res, {
    'landing 200': (r) => r.status === 200,
    'landing has html': (r) => (r.body || '').includes('<html') || (r.body || '').includes('<!DOCTYPE'),
  });

  // 2. Actuator health -- exercises backend container + DB connection pool.
  // Cheaper than the landing page, dominated by JVM dispatch + DB ping.
  // NOTE: path is /actuator/health (no /api prefix). Verified 2026-04-25.
  res = http.get(`${BASE_URL}/actuator/health`, { tags: { endpoint: 'health' } });
  healthLatency.add(res.timings.duration);
  errorRate.add(res.status >= 400);
  check(res, {
    'health 200': (r) => r.status === 200,
    'health UP': (r) => (r.body || '').includes('"UP"') || (r.body || '').includes('UP'),
  });

  // 3. Public business resolver -- exercises the JPA path through the DB
  // for an unauthenticated read, mirroring how a consumer lands on a booking
  // page. We hit a deliberately non-existent slug so we exercise the lookup
  // + 404 path without polluting metrics for any real business. See
  // ops report 2026-04-25 for the laura-clinic 500 bug discovered here.
  res = http.get(`${BASE_URL}/api/public/businesses/by-username/k6-loadtest-noexist`, {
    tags: { endpoint: 'business' },
  });
  businessLatency.add(res.timings.duration);
  // 404 is expected and correct here -- only count 5xx as errors.
  errorRate.add(res.status >= 500);
  check(res, {
    'business 404 (expected)': (r) => r.status === 404,
  });

  // Brief pacing between iterations so a single VU doesn't hammer one endpoint.
  // 50 VU * (1 / 0.5s) ~= 100 iterations/s across 3 endpoints = ~300 RPS peak,
  // which is well above the "50 sustained RPS" target while still being polite
  // to the prod box.
  sleep(0.5);
}

// Custom summary so the human-readable output highlights what matters.
export function handleSummary(data) {
  const m = data.metrics;
  const fmt = (v) => (v == null ? 'n/a' : Number(v).toFixed(2));
  const lines = [
    '================================================================',
    `VINDA k6 baseline -- target=${BASE_URL} mode=${MODE}`,
    '================================================================',
    `Total iterations: ${m.iterations ? m.iterations.values.count : 'n/a'}`,
    `Duration:         ${fmt(m.iteration_duration && m.iteration_duration.values.avg)} ms (avg)`,
    '',
    'Latency p95 (ms):',
    `  landing:        ${fmt(m.landing_latency_ms && m.landing_latency_ms.values['p(95)'])}`,
    `  health:         ${fmt(m.health_latency_ms && m.health_latency_ms.values['p(95)'])}`,
    `  business 404:   ${fmt(m.business_latency_ms && m.business_latency_ms.values['p(95)'])}`,
    `  overall:        ${fmt(m.http_req_duration && m.http_req_duration.values['p(95)'])}`,
    '',
    `Error rate:       ${fmt((m.errors ? m.errors.values.rate : 0) * 100)}%`,
    `HTTP fail rate:   ${fmt((m.http_req_failed ? m.http_req_failed.values.rate : 0) * 100)}%`,
    '',
    'Pass criteria: p95 < 1000ms AND error rate < 1%',
    '================================================================',
  ];
  return {
    'stdout': lines.join('\n') + '\n',
  };
}
