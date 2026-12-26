// Zero-dependency post-deploy smoke test for SRH CinePass.
// Usage:
//   node scripts/smoke-check.mjs
//   BASE_URL=https://srh-cinepass.onrender.com node scripts/smoke-check.mjs

const BASE_URL = (process.env.BASE_URL || "http://localhost:3000").replace(/\/+$/, "");

async function check(name, path, validate) {
  const t0 = performance.now();
  const res = await fetch(`${BASE_URL}${path}`, {
    headers: { Accept: "application/json", "X-Request-Id": "smoke-check-1" },
  });
  const ms = Math.round((performance.now() - t0) * 100) / 100;
  const body = await res.text();
  validate(res, body);
  console.log(`PASS | ${name.padEnd(28)} | HTTP ${res.status} | ${ms} ms`);
}

function assert(cond, msg) {
  if (!cond) throw new Error(msg);
}

async function main() {
  console.log(`Smoke-checking ${BASE_URL}`);
  await check("liveness probe", "/api/health/live", (res) => {
    assert(res.status === 200, `Expected 200, got ${res.status}`);
    assert(res.headers.get("x-request-id") === "smoke-check-1", "Missing X-Request-Id echo");
    assert(res.headers.get("x-content-type-options") === "nosniff", "Missing nosniff header");
    assert(res.headers.get("x-frame-options") === "SAMEORIGIN", "Missing X-Frame-Options");
  });

  await check("readiness probe", "/api/health/ready", (res, body) => {
    assert(res.status === 200, `Expected 200, got ${res.status}`);
    const json = JSON.parse(body);
    assert(json.status === "UP" || json.status === "READY", `Unexpected status: ${json.status}`);
  });

  await check("paginated catalogue", "/api/movies?page=0&size=12", (res, body) => {
    assert(res.status === 200, `Expected 200, got ${res.status}`);
    const json = JSON.parse(body);
    assert(Array.isArray(json.content), "Expected paginated content array");
  });

  await check("auth guard /api/auth/me", "/api/auth/me", (res) => {
    assert(res.status === 401, `Expected 401 for unauthenticated /api/auth/me, got ${res.status}`);
  });

  await check("auth guard /api/theatres/my", "/api/theatres/my", (res) => {
    assert(res.status === 401, `Expected 401 for unauthenticated /api/theatres/my, got ${res.status}`);
  });

  console.log("ALL SMOKE CHECKS PASSED");
}

main().catch((err) => {
  console.error("SMOKE CHECK FAILED:", err.message);
  process.exit(1);
});
