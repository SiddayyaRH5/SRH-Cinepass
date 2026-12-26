# Phase 1: Speed — Report & Verification

> **Environment note:** This preview environment runs Node.js 22 + Express (`server.mjs`) serving `client/dist`. Java 21, Maven, MySQL, and Redis are **not** installed here, so Spring Boot backend code and `HybridCacheArchitectureTests.java` were **not** compiled or executed in this container and must be verified in GitHub Actions CI (`.github/workflows/cinepass-ci.yml`) or locally with Java 21 + Docker. No database schemas were modified and no files were deleted.

## 1. Before / After Measurements (local `http://localhost:3000`, 25 requests per endpoint)

| Endpoint / Asset | Before | After | Change |
| --- | --- | --- | --- |
| `GET /` (HTML) | 1,818 B (`none`), p50 2.64 ms / p95 4.89 ms | **697 B (`br`)**, p50 2.44 ms / p95 6.86 ms | **−61.7% wire bytes** (local CPU overhead for Brotli on p95; CDN edge caches compressed HTML) |
| `GET /api/movies` | 9,749 B (`none`), p50 1.69 ms / p95 2.13 ms | **2,636 B (`br`)**, p50 1.50 ms / p95 2.49 ms | **−73.0% wire bytes** |
| `GET /api/movies/1` | 601 B (`none`), p50 1.31 ms / p95 2.91 ms | **376 B (`br`)**, p50 1.19 ms / p95 1.42 ms | **−37.4% wire bytes** |
| `GET /api/shows/1/seats` | 4,314 B (`none`), p50 1.33 ms / p95 2.53 ms | **322 B (`br`)**, p50 1.22 ms / p95 2.06 ms | **−92.5% wire bytes** |
| `GET /api/health/ready` | 79 B (`none`), p50 1.45 ms / p95 2.94 ms | 79 B (`none`), p50 0.82 ms / p95 0.94 ms | Skipped (< 512 B threshold) |
| Brand logo (`srh-cinepass-logo`) | 1.6 MB PNG | **25 KB WebP** (`24,638 B`) + PNG fallback | **−98.4% size** |
| Hero backdrop (`backgroundImage`) | 2.0 MB PNG | **105 KB WebP** (`107,068 B`) + PNG fallback | **−94.8% size** |
| Auth backdrop (`background`) | 1.9 MB PNG | **84 KB WebP** (`85,582 B`) + PNG fallback | **−95.6% size** |

*(Original PNG files were kept intact as fallbacks.)*

## 2. What Changed

### Frontend & Preview Server
- `server.mjs`:
  - Added native `node:zlib` Brotli (`br`, quality 4) + `gzip` compression middleware for text responses (`HTML`, `CSS`, `JS`, `JSON`, `XML`, `SVG`) >= 512 bytes, setting `Vary: Accept-Encoding`.
  - Added optional `?page=&size=&search=` pagination on `GET /api/movies` with a hard cap of `MAX_PAGE_SIZE = 50` (keeps array response when pagination params are omitted).
- `client/public/assets/srh-cinepass-logo.webp`, `client/public/backgroundImage.webp`, `client/public/background.webp`: Generated via ImageMagick `libwebp 1.2.2` while preserving the original PNGs.
- `client/src/components/BrandLogo.jsx`: Wrapped `<img>` in `<picture>` serving `/assets/srh-cinepass-logo.webp` with PNG fallback (preserving `<img src="/assets/srh-cinepass-logo.png">`).
- `client/src/pages/Home.jsx`: Wrapped hero backdrop in `<picture>` with `/backgroundImage.webp` fallback and marked both the hero backdrop and `FeaturedCenterCard` image `loading="eager" fetchPriority="high"`.
- `client/src/index.css`: Added `image-set()` WebP declarations (with plain PNG fallback lines) on `.cine-auth-backdrop` and `.cine-auth-theatre`.
- `client/src/pages/Movies.jsx`: Added pagination controls (`PAGE_SIZE = 12`) with automatic reset to page 1 when search/filters change.

### Spring Boot Backend (`backend/`)
- `backend/src/main/java/com/srh/cinepass/dto/MoviePageResponse.java`: Created a Redis-JSON-safe paginated response record matching `server.mjs` (avoids caching Spring Data `PageImpl`).
- `backend/src/main/java/com/srh/cinepass/repository/MovieRepository.java`: Added `findActiveMoviesPage(...)` with optional case-insensitive search.
- `backend/src/main/java/com/srh/cinepass/service/MovieService.java`: Added `MAX_PAGE_SIZE = 50` and `getMoviesPage(int page, int size, String search)`.
- `backend/src/main/java/com/srh/cinepass/controller/MovieController.java`: Added `GET /api/movies/paged` (capped at 50 per page, cached as `MoviePageResponse`) while keeping `GET /api/movies` unchanged.
- `backend/src/main/resources/application.properties`: Enabled `server.compression.enabled=true` (gzip fallback for responses >= 1,024 bytes when not served behind CDN Brotli).
- `backend/src/test/java/com/srh/cinepass/HybridCacheArchitectureTests.java`: Added JUnit 5 unit tests covering L1 → L2 → DB lookup order, L1 backfill, Redis/Pub/Sub invalidation, self-echo suppression, circuit breaker transitions, type-mismatch eviction, and disabled cache mode.
- *(From immediately preceding turn)*: Hybrid L1 Caffeine + optional L2 Redis caching classes (`CacheProperties`, `CacheConfig`, `RedisConfig`, `CacheMetricsConfig`, `cache/*`), non-fatal Redis status on `/api/health/ready`, cached `genres` options, cached `reviews` aggregate summary, and `.env.example` `REDIS_*` keys.

## 3. N+1 & Query Audit Notes (No Schema Changes Made)
- `BookingRepository.java` and `TicketRepository.java` already use `LEFT JOIN FETCH` on key read paths.
- **Flagged for Phase 1 CI follow-up:** `Ticket.java` still declares `@OneToOne(fetch = FetchType.EAGER)` on `booking` and `@ManyToOne(fetch = FetchType.EAGER)` on `verifiedBy`. Switching to `LAZY` should only be done once verified against `TicketService` under Spring/Testcontainers CI to prevent `LazyInitializationException`.
- Hibernate SQL query-count measurement (`hibernate.generate_statistics=true` or datasource-proxy) and `EXPLAIN`-backed index proposals should be collected in CI / staging MySQL before proposing any schema migration.

## 4. Verification Results & Commands
- **Executed & passed here:**
  - `compile_applet` (`vite build`) — succeeded.
  - `lint_applet` (`eslint .`) — succeeded.
  - `npm --prefix client test -- src/test/Movies.test.jsx src/test/Layout.test.jsx src/test/api.test.js src/test/Trailers.test.jsx src/test/queryClient.test.js` — **5 test files / 29 tests passed**.
  - Live `server.mjs` check: confirmed `Content-Encoding: br`, `Vary: Accept-Encoding`, `GET /api/movies?page=0&size=999` capped at `size: 50`, and `200 image/webp` responses for all three `.webp` assets.
  - Static Java check: verified zero `com.fasterxml.jackson.databind` imports, zero duplicate `CacheManager` beans, and zero hardcoded Redis credentials/URLs.
- **Must run in CI / Java 21 environment (not run here):**
  - `cd backend && ./mvnw test -Dtest=HybridCacheArchitectureTests`
  - `cd backend && ./mvnw test` (full Testcontainers suite)
  - Real browser Lighthouse/Web Vitals check & MySQL `EXPLAIN` query plan check on staging.

## 5. How to Verify Yourself
1. Reload the app preview, open DevTools → Network:
   - Confirm `srh-cinepass-logo.webp` (~25 KB) and `backgroundImage.webp` (~105 KB) load instead of the 1.6–2.0 MB PNGs.
   - Confirm `/api/movies` returns `Content-Encoding: br` (~2.6 KB).
   - Visit `/movies` and confirm pagination controls appear when more than 12 movies match.
2. Open `/api/movies?page=0&size=999` and verify `size` is capped at `50`.
3. In GitHub Actions / local Java 21, run `mvn -B test -Dtest=HybridCacheArchitectureTests` inside `backend/`.
