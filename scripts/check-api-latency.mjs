#!/usr/bin/env node
/**
 * Lightweight p50 / p95 / p99 API latency smoke checker.
 *
 * Usage:
 *   API_BASE_URL=http://127.0.0.1:3000 node scripts/check-api-latency.mjs
 *
 * Optional env vars:
 *   LATENCY_SAMPLES=12      Number of sequential samples per endpoint (default 10)
 *   REQUEST_TIMEOUT_MS=8000 Per-request timeout in ms (default 8000)
 *   MAX_P95_MS=1500         Optional failure threshold for p95 latency in ms
 */

const baseUrl = (process.env.API_BASE_URL || "http://127.0.0.1:3000").replace(/\/+$/, "");
const samples = Math.max(1, Number(process.env.LATENCY_SAMPLES || 10));
const timeoutMs = Math.max(1000, Number(process.env.REQUEST_TIMEOUT_MS || 8000));
const maxP95Ms = process.env.MAX_P95_MS ? Number(process.env.MAX_P95_MS) : null;

const endpoints = [
  "/api/health/live",
  "/api/health/ready",
  "/api/movies",
  "/api/locations",
];

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, idx)];
}

async function measure(path) {
  const durations = [];
  let failures = 0;

  // One uncounted warmup request avoids cold-start skew in local runs.
  try {
    await fetch(`${baseUrl}${path}`, { signal: AbortSignal.timeout(timeoutMs) });
  } catch {
    // Counted during actual sample loop.
  }

  for (let i = 0; i < samples; i += 1) {
    const start = performance.now();
    try {
      const response = await fetch(`${baseUrl}${path}`, {
        signal: AbortSignal.timeout(timeoutMs),
        headers: { Accept: "application/json" },
      });
      await response.arrayBuffer();
      const elapsed = performance.now() - start;
      durations.push(elapsed);
      if (!response.ok) {
        failures += 1;
      }
    } catch {
      failures += 1;
      durations.push(performance.now() - start);
    }
  }

  const sorted = [...durations].sort((a, b) => a - b);
  return {
    path,
    samples,
    failures,
    min: sorted[0] ?? 0,
    p50: percentile(sorted, 50),
    p95: percentile(sorted, 95),
    p99: percentile(sorted, 99),
    max: sorted[sorted.length - 1] ?? 0,
  };
}

let failed = false;
console.log(`Target: ${baseUrl} (${samples} samples/endpoint, timeout ${timeoutMs}ms)`);
console.log("endpoint            samples  fail   p50ms   p95ms   p99ms   maxms");
for (const path of endpoints) {
  const stats = await measure(path);
  console.log(
    `${stats.path.padEnd(20)}${String(stats.samples).padStart(7)}${String(stats.failures).padStart(6)}` +
      `${stats.p50.toFixed(1).padStart(8)}${stats.p95.toFixed(1).padStart(8)}` +
      `${stats.p99.toFixed(1).padStart(8)}${stats.max.toFixed(1).padStart(8)}`
  );
  if (stats.failures > 0) {
    failed = true;
  }
  if (maxP95Ms !== null && Number.isFinite(maxP95Ms) && stats.p95 > maxP95Ms) {
    console.error(`FAIL: ${stats.path} p95 ${stats.p95.toFixed(1)}ms exceeded MAX_P95_MS=${maxP95Ms}ms`);
    failed = true;
  }
}

if (failed) {
  process.exit(1);
}
