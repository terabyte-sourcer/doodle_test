# Mini Doodle — Meeting Scheduling Platform

A high-performance meeting scheduling platform built with **Spring Boot 4**, **Java 21**, and **PostgreSQL**.  
Users can manage their time slots, schedule meetings, and view calendar availability.

> **Reviewer Quick Start:** Run `docker-compose up --build` then open **http://localhost:8080** to use the frontend UI.  
> Alternatively, run `./demo.sh` after startup to see a complete API walkthrough in the terminal.

---

## Quick Start (Reviewer Guide)

### Prerequisites

- **Docker** & **Docker Compose** (only requirement)

### Option 1: Frontend UI (Recommended)

```bash
# Start everything (app + PostgreSQL + Redis + RabbitMQ)
docker-compose up --build

# Open in browser:
# Frontend UI:    http://localhost:8080
# Swagger UI:     http://localhost:8080/swagger-ui.html
# RabbitMQ UI:    http://localhost:15672 (guest/guest)
```

1. Open **http://localhost:8080**
2. **Register** two users (e.g., Alice and Bob)
3. **Create time slots** for Alice
4. **Book a meeting** — select a free slot, add Bob as participant
5. Go to **Notifications** tab — see the RabbitMQ event appear in real-time
6. **Cancel the meeting** — see the cancellation notification
7. Check **Availability** — see free/busy slots across users (cached in Redis)

### Option 2: Demo Script (Terminal)

```bash
# Start the app
docker-compose up -d --build

# Run the automated demo (wait for app to be ready)
./demo.sh
```

The demo script exercises the complete API workflow:
- ✅ JWT registration & authentication
- ✅ Time slot creation with pagination
- ✅ Meeting booking with RabbitMQ notification events
- ✅ Double-booking prevention (HTTP 409)
- ✅ Aggregated availability query (Redis cached)
- ✅ Meeting cancellation with notification
- ✅ Health check & metrics

### Option 3: Swagger UI

Visit **http://localhost:8080/swagger-ui.html** after startup.

1. Use `POST /api/v1/auth/register` to create a user and get a JWT token
2. Click **Authorize** button → enter the token
3. Test all endpoints directly from the Swagger UI

---

## Architecture

```
┌──────────┐     ┌──────────────┐     ┌─────────────┐     ┌──────────────┐     ┌────────────┐
│ Frontend  │────▶│  Controllers │────▶│  Services   │────▶│ Repositories │────▶│ PostgreSQL │
│  (SPA)   │     │  (REST API)  │     │ (Business)  │     │ (Spring Data)│     │            │
└──────────┘     └──────────────┘     └──────┬──────┘     └──────────────┘     └────────────┘
                        │                     │
                        │                     ├──────▶ Redis (Caching)
                        │                     └──────▶ RabbitMQ (Notifications)
                        │
                        ├── JWT Auth Filter
                        └── Rate Limit Filter
```

### Architecture Decision Records (ADRs)

Below are the key design and technology decisions made during this project, including the reasoning, alternatives I considered, and trade-offs accepted.

---

#### ADR-1: Domain-Driven Design with Aggregate Boundaries

**Decision:** Model the domain as `User → Calendar → TimeSlot` aggregates, with `Meeting` as a separate entity referencing both.

**Why:** Scheduling has inherent invariants (no overlapping slots, no double-booking) that belong in the domain layer, not scattered across controllers or services. The `Calendar` entity owns `TimeSlot` lifecycle and enforces overlap detection via `validateNoOverlap()` — keeping invariants close to the data they protect.

**Alternatives considered:**
- *Anemic domain model* (entities as plain data holders, all logic in services) — rejected because it leads to duplicated validation and harder-to-test business rules.
- *Single User aggregate containing everything* — rejected because `Meeting` spans multiple users, so it can't belong to a single User aggregate.

**Trade-off:** The `Calendar` entity adds a layer of indirection. In a CRUD-only app this would be over-engineering, but for a scheduling domain with real invariants, it pays for itself in correctness.

---

#### ADR-2: Optimistic Locking for Double-Booking Prevention

**Decision:** Use JPA `@Version` on `TimeSlot` to prevent two concurrent requests from booking the same slot.

**Why:** Meeting scheduling is a high-read, low-write workload. Pessimistic locking (`SELECT ... FOR UPDATE`) would serialize all reads, destroying throughput. Optimistic locking allows concurrent reads and detects conflicts only at write time — the right fit for this access pattern.

**How it works:** When two threads try to book the same slot, the first one bumps the `version` column on save. The second one gets an `ObjectOptimisticLockingFailureException` because its version is stale. The `GlobalExceptionHandler` maps this to HTTP 409 Conflict.

**Alternatives considered:**
- *Pessimistic locking* (`@Lock(PESSIMISTIC_WRITE)`) — rejected; too heavy for a read-dominated workload.
- *Application-level `synchronized` block* — rejected; doesn't work in multi-instance deployments.
- *Database advisory locks* — considered; more complex to implement, overkill for this case.

**Verified via:** `ConcurrentBookingTest` — 10 threads compete to book the same slot; exactly 1 succeeds, rest get 409.

---

#### ADR-3: PostgreSQL (Real DB) over H2 for Testing

**Decision:** Use Testcontainers to run integration tests against real PostgreSQL, not H2.

**Why:** H2 doesn't support PostgreSQL-specific features I rely on (exclusion constraints, JPQL nuances, `pg_isready` health checks). Tests passing on H2 but failing on PostgreSQL is a false sense of confidence. Testcontainers spins up a throwaway PostgreSQL container per test suite — same behavior as production.

**Trade-off:** Tests are ~5-10 seconds slower to start (Docker container spin-up). Acceptable for correctness guarantees.

---

#### ADR-4: Redis Caching for Availability Queries

**Decision:** Cache aggregated availability responses in Redis with 30-second TTL, evicted on any slot/meeting mutation.

**Why:** Availability queries are the most expensive operation — they join multiple users' calendars, group slots by user, and compute free/busy sets. In a real-world scenario with many participants, this would be called frequently (e.g., when multiple people are looking at the same scheduling page). Caching eliminates redundant DB queries for the same user set + time range.

**Why 30s TTL?** Short enough that stale data is tolerable (scheduling isn't real-time), long enough to absorb bursts of identical queries.

**Eviction strategy:** `@CacheEvict(allEntries = true)` on slot creation, slot update, meeting creation, and meeting cancellation. I chose "evict all" over "evict by key" because the cache key depends on the set of user IDs, and any user's slot change could affect any combination query.

**Alternatives considered:**
- *No caching* — works for low traffic, but availability is an O(users × slots) query.
- *Caffeine (in-process cache)* — rejected because it doesn't survive restarts and doesn't share across instances.
- *Longer TTL with event-driven invalidation* — considered; adds complexity for marginal benefit at this scale.

---

#### ADR-5: RabbitMQ for Event-Driven Notifications

**Decision:** Publish meeting lifecycle events (CREATED, CANCELLED) to RabbitMQ asynchronously after the booking transaction commits.

**Why:** Notifications are a secondary concern — they must not slow down or break the booking flow. If RabbitMQ is temporarily down, the meeting still gets booked (publisher catches exceptions and logs warnings). This is the classic "at-most-once" pattern, acceptable for notifications.

**Architecture:**
- **Topic exchange** (`doodle.meeting.exchange`) with routing keys (`meeting.created`, `meeting.cancelled`)
- **Separate queues** per event type — allows independent scaling and different consumer retry policies
- **JSON serialization** via `JacksonJsonMessageConverter` — human-readable, debuggable

**Alternatives considered:**
- *Spring `@Async` + ApplicationEvent* — simpler, but no persistence; events lost on crash.
- *Kafka* — overkill for this volume; RabbitMQ's queue semantics (ack/nack, TTL) are a better fit for notifications.
- *Webhooks / HTTP callbacks* — tighter coupling; RabbitMQ provides natural buffering and retry.

**What I'd improve with more time:** Add a dead-letter queue for failed notifications and implement exactly-once delivery via the Outbox pattern (write event to a DB table in the same transaction, then poll-and-publish).

---

#### ADR-6: JWT Stateless Authentication

**Decision:** Use JWT (HS256) for API authentication with BCrypt password hashing.

**Why:** Stateless auth means no server-side session storage — the app can scale horizontally behind a load balancer without sticky sessions. Each request carries its own proof of identity.

**Security measures:**
- BCrypt (cost factor 10) for password storage — slow hashing by design, resistant to brute force
- 256-bit HMAC secret (Base64-encoded)
- 24-hour token expiry (configurable)
- Token validation in a `OncePerRequestFilter` — checked on every request

**Alternatives considered:**
- *Session-based auth with Spring Session + Redis* — works, but adds infrastructure dependency for a simple demo.
- *OAuth2 / OIDC with Keycloak* — production-ready but heavy setup for a case study.
- *API key auth* — too simple; doesn't demonstrate security thinking.

**What I'd improve with more time:** Add refresh tokens, token revocation (via Redis blacklist), and role-based access control (RBAC).

---

#### ADR-7: Token Bucket Rate Limiting

**Decision:** Custom per-IP token bucket rate limiter as a servlet filter.

**Why:** Protects the API from abuse (accidental or malicious). Token bucket is the industry standard algorithm — it allows short bursts (capacity = 20) while enforcing a sustained rate (10 req/sec).

**Implementation:** `ConcurrentHashMap<String, TokenBucket>` keyed by client IP. Each bucket refills at a fixed rate based on elapsed time.

**Alternatives considered:**
- *Spring Cloud Gateway rate limiter* — requires a gateway layer; too heavyweight for a monolith.
- *Resilience4j rate limiter* — good library, but for this case a simple filter demonstrates the algorithm clearly.
- *Redis-based rate limiter* — needed for multi-instance; the in-memory approach works for single-instance demo.

**Trade-off:** In-memory rate limiting doesn't work across multiple app instances. Documented as a scaling consideration — production would use Redis-backed rate limiting.

---

#### ADR-8: Flyway for Database Migrations

**Decision:** Version-controlled SQL migrations via Flyway, with `ddl-auto: validate` (never auto-generate schema).

**Why:** Schema is a first-class concern. Auto-generated DDL (`ddl-auto: update`) is unpredictable in production — it might drop columns, skip indexes, or create incorrect constraints. Flyway ensures every schema change is explicit, reviewable, repeatable, and rollback-aware.

**Migration strategy:** Three migration files (V1: tables + constraints, V2: indexes for performance, V3: exclusion constraints for overlap prevention at DB level).

---

#### ADR-9: Test Strategy (Pyramid)

**Decision:** Implement tests at three levels — unit, integration, and concurrency — following the test pyramid.

| Level | Tests | What's Verified |
|-------|-------|----------------|
| **Unit (Domain)** | `TimeSlotTest`, `MeetingTest` | Entity invariants: time range validation, busy/free state, participant management |
| **Unit (Service)** | `TimeSlotServiceTest`, `MeetingServiceTest` | Business logic with mocked repos: overlap rejection, event publishing, error paths |
| **Integration** | `TimeSlotIntegrationTest`, `MeetingIntegrationTest` | Full HTTP → Controller → Service → DB round-trip via `@SpringBootTest` + Testcontainers |
| **Concurrency** | `ConcurrentBookingTest` | 10 threads racing to book the same slot — proves optimistic locking works |

**Why this mix?** Unit tests are fast and isolate logic. Integration tests catch wiring issues (wrong query, missing annotation, serialization bugs). The concurrency test is specifically designed to validate ADR-2 (optimistic locking) under realistic conditions.

**Test infrastructure decisions:**
- Mock RabbitMQ in tests (no broker dependency) — tests verify the publisher is *called*, not that RabbitMQ works
- Permit-all security config for integration tests — isolates API testing from auth concerns
- Testcontainers for PostgreSQL — same dialect and features as production

### Domain Model

```
User (1) ──── (1) Calendar (1) ──── (*) TimeSlot
                                          │
Meeting (*) ──── (1) TimeSlot             │
Meeting (*) ──── (1) User [organizer]     │
Meeting (*) ──── (*) User [participants]  │
```

- **User**: Platform user with a personal calendar (auto-provisioned)
- **Calendar**: Domain concept managing time slots (only exists in the domain layer)
- **TimeSlot**: Available or busy time block with optimistic locking
- **Meeting**: Scheduled from a free slot, with title, description, and participants

---

## Features

### 🌐 Frontend UI

A clean, modern single-page application served from Spring Boot's static resources:
- **No build tools required** — pure HTML, CSS, and vanilla JavaScript
- Login / Register with JWT authentication
- Create and manage time slots with date filtering
- Book meetings from free slots with participant selection
- Cancel meetings (frees the slot)
- Real-time notification panel showing RabbitMQ events
- Aggregated availability view (Redis-cached results)
- Pagination for all list views
- Toast notifications for user feedback

### 🔐 Authentication & Authorization (JWT)
- Stateless JWT-based authentication
- BCrypt password hashing
- Register and login endpoints
- All API endpoints protected (except auth, Swagger, Actuator, frontend)
- Token expiration: 24 hours (configurable)
- Swagger UI has **Authorize** button for JWT testing

### 🚀 Redis Caching
- Aggregated availability queries cached for 30 seconds
- Cache automatically evicted when slots/meetings are created, updated, or deleted
- Reduces database load on high-traffic availability endpoints

### 📄 Pagination
- All list endpoints support `page`, `size`, and `sort` parameters
- Uses Spring Data's `Pageable` abstraction
- Default page sizes: Users (20), Slots (50), Meetings (20)

### 📧 Event-Driven Notifications (RabbitMQ)
- Meeting creation/cancellation events published to RabbitMQ
- Asynchronous notification processing decoupled from booking flow
- Topic exchange with separate queues for created/cancelled events
- **Notifications endpoint** (`GET /api/v1/notifications`) shows events in the frontend
- Failure-tolerant: notification failures don't break the booking process
- RabbitMQ Management UI at `http://localhost:15672` (guest/guest)

### 🛡️ Rate Limiting
- Token bucket algorithm per client IP address
- Default: 10 requests/second with burst capacity of 20
- Returns `429 Too Many Requests` when exceeded
- Configurable via application properties

---

## API Documentation

### Swagger UI

Once running, visit: **http://localhost:8080/swagger-ui.html**

OpenAPI spec: **http://localhost:8080/api-docs**

### Endpoints

#### Authentication (Public)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/auth/register` | Register a new user (returns JWT token) |
| `POST` | `/api/v1/auth/login` | Login with email/password (returns JWT token) |

#### Users (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/users` | Create a new user (auto-creates calendar) |
| `GET` | `/api/v1/users/{userId}` | Get user details |
| `GET` | `/api/v1/users?page=0&size=20` | List all users (paginated) |

#### Time Slots (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/users/{userId}/slots` | Create a time slot |
| `PUT` | `/api/v1/users/{userId}/slots/{slotId}` | Update a time slot |
| `DELETE` | `/api/v1/users/{userId}/slots/{slotId}` | Delete a time slot |
| `GET` | `/api/v1/users/{userId}/slots?from=&to=&busy=&page=0&size=50` | Query slots (paginated) |

#### Meetings (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/meetings` | Book a meeting from a free slot |
| `GET` | `/api/v1/meetings/{meetingId}` | Get meeting details |
| `GET` | `/api/v1/users/{userId}/meetings?from=&to=&page=0&size=20` | Get user's meetings (paginated) |
| `DELETE` | `/api/v1/meetings/{meetingId}` | Cancel a meeting |

#### Availability (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/v1/availability?userIds=&from=&to=` | Aggregated availability (cached in Redis, 30s TTL) |

#### Notifications (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/v1/notifications` | Recent RabbitMQ notification events |

---

## Testing

### Run Tests

```bash
# Requires Docker (for Testcontainers)
./gradlew test
```

All **37 tests pass** ✅ — no broken or skipped tests.

### Test Categories

| Test | Description |
|------|-------------|
| `TimeSlotTest` | Domain entity invariants (time range, busy/free) |
| `MeetingTest` | Domain entity creation, participants management |
| `TimeSlotServiceTest` | Service layer unit tests with mocks |
| `MeetingServiceTest` | Booking logic, double-booking prevention, event publishing |
| `TimeSlotIntegrationTest` | Full CRUD via REST API + PostgreSQL (paginated) |
| `MeetingIntegrationTest` | Full meeting lifecycle: create → book → query → cancel |
| `ConcurrentBookingTest` | 10 threads competing to book the same slot (only 1 succeeds) |

### Test Infrastructure
- **Testcontainers** for PostgreSQL (real database, not H2)
- **Mock RabbitMQ** (no broker needed for tests)
- **Permit-all security** config for integration tests
- **In-memory cache** (no Redis needed for tests)

---

## Metrics & Monitoring

Spring Actuator endpoints available at:

| Endpoint | Description |
|----------|-------------|
| `/actuator/health` | Application health check |
| `/actuator/metrics` | Application metrics |
| `/actuator/info` | Application info |

Custom business metrics:
- `doodle.slots.created` — Time slots created
- `doodle.slots.deleted` — Time slots deleted
- `doodle.meetings.booked` — Meetings booked
- `doodle.meetings.cancelled` — Meetings cancelled
- `doodle.meetings.conflicts` — Double-booking attempts
- `doodle.slots.overlap_rejected` — Overlap rejections
- `doodle.availability.query.duration` — Availability query latency

---

## Tech Stack

- **Java 21** with Records, Pattern Matching
- **Spring Boot 4.0** (Web MVC, Data JPA, Validation, Actuator, Security, AMQP, Data Redis)
- **PostgreSQL 17** with Flyway migrations & exclusion constraints
- **Redis 7** for caching (aggregated availability queries)
- **RabbitMQ 3** for event-driven meeting notifications
- **JWT (jjwt)** for stateless authentication
- **Testcontainers** for integration testing
- **springdoc-openapi** for Swagger/OpenAPI documentation
- **Docker & Docker Compose** for containerized deployment
- **Vanilla JS frontend** — no build tools, no npm

## Project Structure

```
src/main/
├── java/com/example/doodle/
│   ├── DoodleApplication.java          # Entry point
│   ├── config/                         # Configuration
│   │   ├── CacheConfig.java            # Redis caching (@EnableCaching)
│   │   ├── MetricsConfig.java          # Custom Micrometer metrics
│   │   ├── OpenApiConfig.java          # Swagger/OpenAPI + JWT auth
│   │   ├── RabbitMQConfig.java         # RabbitMQ exchanges & queues
│   │   └── SecurityConfig.java         # Spring Security + JWT
│   ├── controller/                     # REST controllers
│   │   ├── AuthController.java         # Register & Login
│   │   ├── UserController.java
│   │   ├── TimeSlotController.java
│   │   ├── MeetingController.java
│   │   └── NotificationController.java # View RabbitMQ events
│   ├── domain/                         # JPA entities (DDD aggregates)
│   │   ├── User.java
│   │   ├── Calendar.java
│   │   ├── TimeSlot.java
│   │   └── Meeting.java
│   ├── dto/                            # Request/Response DTOs (Records)
│   ├── event/                          # Event-driven notifications
│   │   ├── MeetingEvent.java           # Event DTO
│   │   ├── MeetingEventPublisher.java  # Publishes to RabbitMQ
│   │   └── NotificationListener.java   # Consumes & stores events
│   ├── exception/                      # Custom exceptions + Global handler
│   ├── filter/                         # HTTP filters
│   │   └── RateLimitFilter.java        # Token bucket rate limiter
│   ├── repository/                     # Spring Data JPA repositories
│   ├── security/                       # JWT security
│   │   ├── JwtService.java             # Token generation & validation
│   │   └── JwtAuthenticationFilter.java
│   └── service/                        # Business logic layer
│       ├── UserService.java
│       ├── TimeSlotService.java
│       └── MeetingService.java
└── resources/
    ├── application.yaml                # App config
    ├── db/migration/                   # Flyway migrations (V1–V3)
    └── static/                         # Frontend SPA
        ├── index.html
        ├── css/styles.css
        └── js/app.js

demo.sh                                # Automated API demo script
docker-compose.yml                     # Full stack (app + DB + Redis + RabbitMQ)
Dockerfile                             # Multi-stage production build
```

---

## Scalability Considerations

- **Optimistic locking** on TimeSlot prevents double-booking without pessimistic locks
- **Database indexes** on `(calendar_id, start_time, end_time)` and `(calendar_id, is_busy)`
- **PostgreSQL exclusion constraints** for DB-level overlap prevention
- **Redis caching** reduces DB load for availability queries (30s TTL)
- **Connection pooling** via HikariCP (20 max connections)
- **Read-only transactions** for query operations
- **Batch user lookups** (`findAllByIdIn`) to avoid N+1 queries
- **Async notifications** via RabbitMQ decouple notification from booking
- **Pagination** prevents large result sets from overwhelming memory
- **Stateless JWT auth** enables horizontal scaling without session replication

---

## What I'd Improve with More Time

These are concrete next steps I would pursue if this were a real production project:

| Area | Improvement | Why |
|------|------------|-----|
| **Messaging** | Transactional Outbox pattern — write events to a `outbox` table in the same DB transaction, then poll-and-publish to RabbitMQ | Guarantees exactly-once delivery; current "publish after commit" can lose events on app crash |
| **Auth** | Refresh tokens + token revocation (Redis blacklist) + RBAC roles (ADMIN, USER) | Current JWT has no revocation mechanism; refresh tokens reduce re-login friction |
| **Rate Limiting** | Redis-backed distributed rate limiter (e.g., sliding window in Redis) | Current in-memory limiter doesn't work across multiple app instances |
| **Caching** | Granular cache keys (per user) instead of `allEntries` eviction | Reduces cache churn — currently any slot change evicts the entire cache |
| **Observability** | Structured logging (JSON), distributed tracing (OpenTelemetry), Grafana dashboards | Micrometer metrics are in place but not visualized; tracing would help debug cross-service issues |
| **Testing** | Contract tests (Spring Cloud Contract or Pact), load tests (Gatling/k6) | Integration tests verify correctness, not performance under load |
| **API** | HATEOAS links, API versioning via headers, WebSocket for real-time notifications | Currently polling for notifications; WebSocket would be more efficient |
| **Infrastructure** | Kubernetes manifests, health-check based rolling deploys, secrets management (Vault) | Docker Compose is for dev; K8s is the production deployment target |
