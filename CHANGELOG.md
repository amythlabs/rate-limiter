# Changelog

## 0.2.1

Security update for dependencies; no code changes.

- Built against Spring Boot 4.1.4 / Spring Framework 7.0.12 (was 4.1.2 / 7.0.10), which fixes
  CVE-2026-59374, CVE-2026-59430, CVE-2026-59431 and other Spring Framework advisories fixed in 7.0.11.
- The library itself is not affected: it doesn't use Spring data binding, and its SpEL keys are
  written by the developer (not by request input) and run in a restricted `SimpleEvaluationContext`.
  Applications that manage versions with the Spring Boot BOM already get their own Spring Framework version.

## 0.2.0

Requires **Spring Boot 4.x** (Java 17+). Use 0.1.0 for Spring Boot 3.

### Security fixes
- **Client IP can no longer be spoofed.** 0.1.0 trusted the first `X-Forwarded-For` value from
  anyone, so a client could bypass IP limits by sending a random value on every request. Proxy
  headers are now only read from `ratelimit.client-ip.trusted-proxies`, right to left.
- **Missing key values no longer share one bucket.** A missing header/cookie/user used to map
  to `noheader`/`nocookie`/`nouser`, letting one client exhaust the limit for everyone. They now
  fall back to the client IP.
- Header, cookie and SpEL key values are hashed before they are stored.
- SpEL keys run in a restricted `SimpleEvaluationContext` and are parsed once.

### Fixes
- **Counters are separate per rule.** Previously every annotated endpoint used the same counter
  for a key, so calls to one endpoint used up the budget of another.
- **One store operation per request.** The 60-bucket sliding window made 60 Redis calls per
  request; the new sliding window counter needs one atomic Lua script call.
- Redis failures no longer turn into errors for every request (see `fail-mode`).
- The in-memory store now expires counters.
- Removed `System.out.println` from the request path.
- WebFlux no longer blocks the event loop (`USER` strategy and store calls).

### New
- Repeatable `@RateLimit` and a `name` attribute.
- Path policies: `ratelimit.policies` (applied before Spring Security).
- `ratelimit.fail-mode`: `FALLBACK_LOCAL` (default), `ALLOW`, `DENY`.
- `RateLimitExceededHandler` / `ReactiveRateLimitExceededHandler` and an RFC 9457 default body.
- Metrics tagged by rule; `ratelimit.store.errors`; policies in `/actuator/ratelimit`.
- `ratelimit.enabled`, `ratelimit.send-headers`, `ratelimit.filter-order`.

### Breaking changes
- `RateLimitStore` has a new single method, `tryAcquire(...)` (custom stores must be updated).
- `SlidingWindowRateLimiter(store, clock)` — the `buckets` argument is gone.
- `HitResult` now carries `limit` and `retryAfter`; `LimitRule` has a `name`.
- Removed properties: `sliding-buckets`, `include-forwarded-for`, `default-permits`,
  `default-window`, `default-strategy` (use `client-ip.*` and `policies`).
- Packages moved: `autoconfigure.interceptor`/`mvc` → `autoconfigure.servlet`,
  `autoconfigure.webflux` → `autoconfigure.reactive`. `RateLimitMetricsBinder` now implements
  the new `RateLimitMetrics` interface.
- Rejections now have an `application/problem+json` body (previously empty).

## 0.1.0
- Initial release.
