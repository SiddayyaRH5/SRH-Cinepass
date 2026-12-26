// Zero-dependency ramp load test for SRH CinePass (local preview or staging).
// Usage:
//   node load-tests/cinepass-load-test.mjs
//   BASE_URL=https://staging.example.com LEVELS=10,50,100 DURATION_SEC=5 node load-tests/cinepass-load-test.mjs

const BASE_URL = (process.env.BASE_URL || "http://localhost:3000").replace(/\/+$/, "");
const LEVELS = (process.env.LEVELS || "10,50,100,200")
  .split(",")
  .map((v) => Number.parseInt(v.trim(), 10))
  .filter((v) => Number.isFinite(v) && v > 0);
const DURATION_SEC = Math.max(1, Number.parseInt(process.env.DURATION_SEC || "3", 10) || 3);

// Realistic public read mix: browse list, movie details, live seats, readiness probe.
const TARGETS = [
  "/api/movies?page=0&size=12",
  "/api/movies/1",
  "/api/shows/1/seats",
  "/api/health/ready",
];

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, idx)];
}

async function runStage(concurrency) {
  const latencies = [];
  let ok = 0;
  let errors = 0;
  let status429 = 0;
  let counter = 0;

  const startMs = Date.now();
  const stopAt = startMs + DURATION_SEC * 1000;

  async function worker() {
    while (Date.now() < stopAt) {
      const target = TARGETS[counter++ % TARGETS.length];
      const t0 = performance.now();
      try {
        const res = await fetch(`${BASE_URL}${target}`, {
          headers: { "Accept-Encoding": "br, gzip" },
        });
        await res.arrayBuffer();
        const elapsed = performance.now() - t0;
        latencies.push(elapsed);
        if (res.ok) ok++;
        else if (res.status === 429) status429++;
        else errors++;
      } catch {
        latencies.push(performance.now() - t0);
        errors++;
      }
    }
  }

  await Promise.all(Array.from({ length: concurrency }, () => worker()));
  const elapsedSec = Math.max(0.001, (Date.now() - startMs) / 1000);
  latencies.sort((a, b) => a - b);

  const total = ok + errors + status429;
  const rps = total / elapsedSec;
  const errorPct = total ? ((errors + status429) / total) * 100 : 0;

  return {
    concurrency,
    total,
    ok,
    errors,
    status429,
    rps: Math.round(rps * 10) / 10,
    p50: Math.round(percentile(latencies, 50) * 100) / 100,
    p95: Math.round(percentile(latencies, 95) * 100) / 100,
    p99: Math.round(percentile(latencies, 99) * 100) / 100,
    errorPct: Math.round(errorPct * 100) / 100,
  };
}

async function main() {
  console.log(`Load test target: ${BASE_URL} | levels: ${LEVELS.join(", ")} | ${DURATION_SEC}s/stage`);
  console.log("conc | reqs |   rps   | p50 ms | p95 ms | p99 ms | err%  | 429");
  console.log("-----+------+---------+--------+--------+--------+-------+----");
  const results = [];
  for (const level of LEVELS) {
    const r = await runStage(level);
    results.push(r);
    console.log(
      `${String(r.concurrency).padStart(4)} | ${String(r.total).padStart(4)} | ${String(r.rps).padStart(7)} | ${String(r.p50).padStart(6)} | ${String(r.p95).padStart(6)} | ${String(r.p99).padStart(6)} | ${String(r.errorPct).padStart(5)} | ${r.status429}`
    );
  }
  console.log("\nJSON_SUMMARY=" + JSON.stringify({ baseUrl: BASE_URL, durationSec: DURATION_SEC, results }));
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
