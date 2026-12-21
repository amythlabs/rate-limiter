# Rate Limiter for Spring Boot

[![License](https://img.shields.io/badge/license-Apache%202-blue.svg)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.amythlabs/spring-boot-starter-rate-limiter.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.amythlabs/spring-boot-starter-rate-limiter)

A **Spring Boot 4** starter for HTTP rate limiting, for both **MVC** and **WebFlux**.
Annotate endpoints, or limit whole path groups from configuration. Counters live in memory
(Caffeine) or in Redis, shared by every instance.

> Spring Boot 3.x? Use version `0.1.0`. See [CHANGELOG.md](CHANGELOG.md) for what changed in 0.2.0.

---

## Features
- `@RateLimit` on methods or controller classes — **repeatable**, so one endpoint can have several limits.
- **Path policies** in `application.yml` (e.g. 300 requests/min per IP for `/api/**`), applied before Spring Security.
- **Sliding window counter** algorithm: smooth, no bursts at window edges, and **one atomic store operation per request** (a single Lua script call on Redis).
- Keys: client IP (default), header, cookie, authenticated user, or a SpEL expression.
- **Safe client IP**: proxy headers are only trusted from proxies you list, so clients can't dodge limits with a fake `X-Forwarded-For`.
- **Resilient Redis**: if Redis fails, keep limiting in memory (default), or fail open / closed.
- Counters are separate per rule; secret key values (API keys, cookies) are hashed before storage.
- Standard headers: `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-RateLimit-Reset`, `Retry-After`.
- RFC 9457 `application/problem+json` rejection body, replaceable with your own handler.
- Micrometer metrics per rule and an Actuator endpoint (`/actuator/ratelimit`).

---

## Getting started

### 1. Add the dependency

```xml
<dependency>
  <groupId>io.github.amythlabs</groupId>
  <artifactId>spring-boot-starter-rate-limiter</artifactId>
  <version>0.2.1</version>
</dependency>

<!-- Optional: shared counters across instances -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>

<!-- Optional: metrics and /actuator/ratelimit -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

Gradle: `implementation("io.github.amythlabs:spring-boot-starter-rate-limiter:0.2.1")`

### 2. Annotate endpoints

```java
@RestController
@RequestMapping("/api")
public class AccountController {

    // 5 per minute per client IP
    @RateLimit(permits = 5, window = 1, unit = TimeUnit.MINUTES)
    @GetMapping("/data")
    public Data data() { ... }

    // Two limits: per IP and per account
    @RateLimit(name = "login-ip",      permits = 5,  window = 1, unit = TimeUnit.MINUTES)
    @RateLimit(name = "login-account", permits = 10, window = 1, unit = TimeUnit.HOURS,
               key = "#request.getParameter('email')")
    @PostMapping("/login")
    public Token login(...) { ... }

    // 100 per hour per signed-in user (Principal name)
    @RateLimit(permits = 100, window = 1, unit = TimeUnit.HOURS, strategy = KeyStrategy.USER)
    @PostMapping("/reports")
    public Report report(...) { ... }
}
```

| Attribute | Default | Meaning |
|---|---|---|
| `name` | `Class#method` | Rule name: counters, metrics tag and error body use it. Same name = shared budget. |
| `permits` | 60 | Requests allowed per window. |
| `window`, `unit` | 60 seconds | Window length. |
| `strategy` | `IP` | `IP`, `HEADER`, `COOKIE`, `USER` (or `CUSTOM` with `key`). |
| `strategyArg` | | Header or cookie name. |
| `key` | | SpEL on `#request` (`HttpServletRequest` / `ServerHttpRequest`); overrides `strategy`. |
| `sendHeaders` | true | Add rate-limit headers. |
| `httpStatus` | 429 | Status when the limit is hit. |

When a key value is missing (no header, no cookie, anonymous user), the request is limited by
client IP instead — never by a shared "unknown" bucket that one client could exhaust for everyone.

### 3. Configure

```yaml
ratelimit:
  enabled: true
  backend: redis                 # caffeine (default, per instance) | redis (shared)
  redis-key-prefix: "rl:"
  fail-mode: fallback-local      # when Redis fails: fallback-local (default) | allow | deny
  send-headers: true

  client-ip:
    # Proxies allowed to tell us the client IP. Empty (default) = use the connection address.
    trusted-proxies: [10.0.0.0/8, 172.16.0.0/12]
    header: X-Forwarded-For      # or CF-Connecting-IP / X-Real-IP set by your proxy

  policies:                      # path-based limits, keyed by client IP
    - name: api
      paths: ["/api/**"]
      exclude-paths: ["/api/health"]
      permits: 300
      window: 1m
```

**Behind a proxy or CDN:** list the proxy's addresses in `trusted-proxies`. With
`X-Forwarded-For`, entries are read right to left and the first address that isn't a trusted
proxy is the client, so values a client adds itself are ignored.

### 4. Customise the rejection response

```java
@Bean
RateLimitExceededHandler rateLimitExceededHandler() {          // MVC
    return (request, response, rejection) -> {
        response.setStatus(429);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"rate_limited\",\"retryAfter\":"
                + rejection.result().retryAfterSeconds() + "}");
    };
}
```
For WebFlux declare a `ReactiveRateLimitExceededHandler`.

Default body:
```json
{"type":"about:blank","title":"Too Many Requests","status":429,
 "detail":"Rate limit exceeded. Try again in 12 seconds.","instance":"/api/login",
 "rule":"login-ip","retryAfterSeconds":12}
```

## How it works

Sliding window counter: for each rule and key there is a counter for the current fixed window and
one for the previous window. The rate over the last window is estimated as
`previous × (1 − elapsed fraction) + current`. A request is allowed when that estimate plus one
fits within `permits`; the check and increment are one atomic operation (a Lua script on Redis),
and rejected requests are not counted. Redis keys use a hash tag, so it works with Redis Cluster.

Policies run in a servlet filter / `WebFilter` ordered before Spring Security (`ratelimit.filter-order`,
default -110), so floods are rejected before authentication work. Annotations run after
security, so `KeyStrategy.USER` sees the signed-in user.

## Observability
- `ratelimit.allowed{rule,backend,algo}`, `ratelimit.blocked{rule,backend,algo}`, `ratelimit.store.errors{backend}`
- `GET /actuator/ratelimit` — totals and configured policies (expose it with `management.endpoints.web.exposure.include`).

## Samples
- [samples/demo-mvc](samples/demo-mvc) — Redis, policies, repeated limits (`REDIS_URL` env var)
- [samples/demo-webflux](samples/demo-webflux) — SSE endpoints

## Contributing
See [CONTRIBUTING.md](CONTRIBUTING.md). Build with `mvn clean verify` (Docker is needed for the Redis tests; they are skipped without it).

## License
Apache 2.0 — see [LICENSE](LICENSE).
