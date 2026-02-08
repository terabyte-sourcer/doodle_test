# Mini Doodle - Meeting Scheduling Platform

A high-performance meeting scheduling platform built with **Spring Boot 4**, **Java 21**, and **PostgreSQL**.
Users can manage their time slots, schedule meetings, and view calendar availability.

## Architecture

```
┌─────────────┐     ┌─────────────┐     ┌──────────────┐     ┌────────────┐
│ Controllers  │────▶│  Services   │────▶│ Repositories │────▶│ PostgreSQL │
│  (REST API)  │     │  (Business  │     │  (Spring     │     │  Database  │
│              │     │   Logic)    │     │   Data JPA)  │     │            │
└─────────────┘     └─────────────┘     └──────────────┘     └────────────┘
       │                    │                                       ▲
       │                    ├──────▶ Redis (Caching)                │
       │                    └──────▶ RabbitMQ (Notifications)       │
       │                                                           │
       ├── JWT Auth Filter ─────────────────────────────────────────┘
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

## Quick Start

### Prerequisites

- Docker & Docker Compose

### Run with Docker Compose

```bash
docker-compose up --build
```

The application starts at **http://localhost:8080**.

Services included:
- **App**: Spring Boot on port `8080`
- **PostgreSQL**: Database on port `5432`
- **Redis**: Cache on port `6379`
- **RabbitMQ**: Message broker on port `5672` (management UI: `15672`)

### Run Locally (Development)

Prerequisites: Java 21, PostgreSQL, Redis, RabbitMQ running locally

```bash
# Start infrastructure
docker run -d --name doodle-db \
  -e POSTGRES_DB=doodle -e POSTGRES_USER=doodle -e POSTGRES_PASSWORD=doodle \
  -p 5432:5432 postgres:17-alpine

docker run -d --name doodle-redis -p 6379:6379 redis:7-alpine

docker run -d --name doodle-rabbit \
  -p 5672:5672 -p 15672:15672 rabbitmq:3-management-alpine

# Run the application
./gradlew bootRun
```

## Authentication

The API uses **JWT (JSON Web Token)** authentication. All endpoints except `/api/v1/auth/**`, Swagger UI, and Actuator require a valid JWT token.

### Register & Login

```bash
# 1. Register a new user
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name": "Alice", "email": "alice@example.com", "password": "secret123"}'

# Response includes JWT token:
# {"userId":"...","email":"alice@example.com","token":"eyJ...","tokenType":"Bearer"}

# 2. Login with existing credentials
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email": "alice@example.com", "password": "secret123"}'
```

### Using the Token

Include the JWT token in the `Authorization` header for all protected endpoints:

```bash
curl -H "Authorization: Bearer <your-jwt-token>" \
  http://localhost:8080/api/v1/users
```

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

### Pagination

All list endpoints support pagination via query parameters:

| Parameter | Default | Description |
|-----------|---------|-------------|
| `page` | `0` | Page number (0-indexed) |
| `size` | `20` | Page size |
| `sort` | varies | Sort field and direction (e.g., `sort=startTime,asc`) |

Response format (Spring Page):
```json
{
  "content": [...],
  "pageable": { "pageNumber": 0, "pageSize": 20 },
  "totalElements": 150,
  "totalPages": 8,
  "last": false
}
```

### Example Usage (cURL)

```bash
# 1. Register users
ALICE=$(curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name": "Alice", "email": "alice@example.com", "password": "secret123"}')

TOKEN=$(echo $ALICE | jq -r '.token')
ALICE_ID=$(echo $ALICE | jq -r '.userId')

BOB=$(curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name": "Bob", "email": "bob@example.com", "password": "secret456"}')
BOB_ID=$(echo $BOB | jq -r '.userId')

# 2. Create a time slot for Alice
SLOT=$(curl -s -X POST http://localhost:8080/api/v1/users/$ALICE_ID/slots \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"startTime": "2026-03-15T09:00:00", "endTime": "2026-03-15T10:00:00"}')
SLOT_ID=$(echo $SLOT | jq -r '.id')

# 3. Book a meeting
curl -X POST http://localhost:8080/api/v1/meetings \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d "{
    \"slotId\": \"$SLOT_ID\",
    \"organizerId\": \"$ALICE_ID\",
    \"title\": \"Sprint Planning\",
    \"description\": \"Bi-weekly sprint planning session\",
    \"participantIds\": [\"$BOB_ID\"]
  }"

# 4. Query availability (cached in Redis for 30s)
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/availability?userIds=$ALICE_ID,$BOB_ID&from=2026-03-15T00:00:00&to=2026-03-15T23:59:59"

# 5. Query Alice's meetings (paginated)
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/users/$ALICE_ID/meetings?from=2026-03-15T00:00:00&to=2026-03-15T23:59:59&page=0&size=10"
```

## Testing

### Run Tests

```bash
# Requires Docker (for Testcontainers)
./gradlew test
```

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

## Features

### 🔐 Authentication & Authorization (JWT)
- Stateless JWT-based authentication
- BCrypt password hashing
- Register and login endpoints
- All API endpoints protected (except auth, Swagger, Actuator)
- Token expiration: 24 hours (configurable)

### 🚀 Redis Caching
- Aggregated availability queries cached for 30 seconds
- Cache automatically evicted when slots/meetings are created, updated, or deleted
- Reduces database load on high-traffic availability endpoints
- Simple in-memory cache fallback for tests

### 📄 Pagination
- All list endpoints support `page`, `size`, and `sort` parameters
- Uses Spring Data's `Pageable` abstraction
- Default page sizes: Users (20), Slots (50), Meetings (20)

### 📧 Event-Driven Notifications (RabbitMQ)
- Meeting creation/cancellation events published to RabbitMQ
- Asynchronous notification processing decoupled from booking flow
- Topic exchange with separate queues for created/cancelled events
- Failure-tolerant: notification failures don't break the booking process
- RabbitMQ Management UI at `http://localhost:15672` (guest/guest)

### 🛡️ Rate Limiting
- Token bucket algorithm per client IP address
- Default: 10 requests/second with burst capacity of 20
- Returns `429 Too Many Requests` when exceeded
- Configurable via application properties
- In production: replace with Redis-based distributed rate limiter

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

## Project Structure

```
src/main/java/com/example/doodle/
├── DoodleApplication.java          # Entry point
├── config/                         # Configuration
│   ├── CacheConfig.java            # Redis caching (@EnableCaching)
│   ├── MetricsConfig.java          # Custom Micrometer metrics
│   ├── OpenApiConfig.java          # Swagger/OpenAPI
│   ├── RabbitMQConfig.java         # RabbitMQ exchanges & queues
│   └── SecurityConfig.java         # Spring Security + JWT
├── controller/                     # REST controllers
│   ├── AuthController.java         # Register & Login
│   ├── UserController.java
│   ├── TimeSlotController.java
│   └── MeetingController.java
├── domain/                         # JPA entities (DDD aggregates)
│   ├── User.java
│   ├── Calendar.java
│   ├── TimeSlot.java
│   └── Meeting.java
├── dto/                            # Request/Response DTOs (Records)
│   ├── LoginRequest.java
│   ├── RegisterRequest.java
│   ├── AuthResponse.java
│   └── ...
├── event/                          # Event-driven notifications
│   ├── MeetingEvent.java           # Event DTO
│   ├── MeetingEventPublisher.java  # Publishes to RabbitMQ
│   └── NotificationListener.java   # Consumes & processes events
├── exception/                      # Custom exceptions + Global handler
├── filter/                         # HTTP filters
│   └── RateLimitFilter.java        # Token bucket rate limiter
├── repository/                     # Spring Data JPA repositories
├── security/                       # JWT security
│   ├── JwtService.java             # Token generation & validation
│   └── JwtAuthenticationFilter.java
└── service/                        # Business logic layer
    ├── UserService.java
    ├── TimeSlotService.java
    └── MeetingService.java
```

## Scalability Considerations

- **Optimistic locking** on TimeSlot prevents double-booking without pessimistic locks
- **Database indexes** on `(calendar_id, start_time, end_time)` and `(calendar_id, is_busy)` for fast queries
- **PostgreSQL exclusion constraints** for DB-level overlap prevention under concurrent inserts
- **Redis caching** reduces DB load for high-traffic availability queries (30s TTL)
- **Connection pooling** via HikariCP (20 max connections configurable)
- **Read-only transactions** for query operations to optimize database resource usage
- **Batch user lookups** (`findAllByIdIn`) to avoid N+1 queries for participants
- **Async notifications** via RabbitMQ decouple notification from booking performance
- **Pagination** prevents large result sets from overwhelming memory/network
- **Stateless JWT auth** enables horizontal scaling without session replication
