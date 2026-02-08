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

### Design Decisions

| Decision | Rationale |
|----------|-----------|
| **DDD with Aggregates** | User → Calendar → TimeSlot hierarchy enforces domain invariants |
| **Optimistic Locking** | `@Version` on TimeSlot prevents double-booking with high read throughput |
| **Flyway Migrations** | Version-controlled schema changes, reproducible across environments |
| **DTOs (Records)** | Java records decouple API from domain; immutable, concise |
| **DB-level overlap checks** | Concurrent-safe slot overlap detection via PostgreSQL exclusion constraints |
| **Testcontainers** | Integration tests run against real PostgreSQL, not H2 |
| **Redis Caching** | Aggregated availability queries cached for 30s to reduce DB load |
| **JWT Authentication** | Stateless auth with BCrypt password hashing, no server-side sessions |
| **RabbitMQ Events** | Asynchronous meeting notifications decoupled from booking flow |
| **Token Bucket Rate Limiting** | Per-IP rate limiter protects API from abuse |
| **Pagination** | All list endpoints support Spring Data `Pageable` for large datasets |
| **Frontend SPA** | Vanilla JS (no build tools) — demonstrates all features in-browser |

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
