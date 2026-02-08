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
```

### Design Decisions

| Decision | Rationale |
|----------|-----------|
| **DDD with Aggregates** | User → Calendar → TimeSlot hierarchy enforces domain invariants |
| **Optimistic Locking** | `@Version` on TimeSlot prevents double-booking with high read throughput |
| **Flyway Migrations** | Version-controlled schema changes, reproducible across environments |
| **DTOs (Records)** | Java records decouple API from domain; immutable, concise |
| **DB-level overlap checks** | Concurrent-safe slot overlap detection via SQL queries |
| **Testcontainers** | Integration tests run against real PostgreSQL, not H2 |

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

### Run Locally (Development)

Prerequisites: Java 21, PostgreSQL running on localhost:5432

```bash
# Start PostgreSQL
docker run -d --name doodle-db \
  -e POSTGRES_DB=doodle \
  -e POSTGRES_USER=doodle \
  -e POSTGRES_PASSWORD=doodle \
  -p 5432:5432 \
  postgres:17-alpine

# Run the application
./gradlew bootRun
```

## API Documentation

### Swagger UI

Once running, visit: **http://localhost:8080/swagger-ui.html**

OpenAPI spec: **http://localhost:8080/api-docs**

### Endpoints

#### Users

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/users` | Create a new user (auto-creates calendar) |
| `GET` | `/api/v1/users/{userId}` | Get user details |
| `GET` | `/api/v1/users` | List all users |

#### Time Slots

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/users/{userId}/slots` | Create a time slot |
| `PUT` | `/api/v1/users/{userId}/slots/{slotId}` | Update a time slot |
| `DELETE` | `/api/v1/users/{userId}/slots/{slotId}` | Delete a time slot |
| `GET` | `/api/v1/users/{userId}/slots?from=&to=&busy=` | Query slots in time range |

#### Meetings

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/meetings` | Book a meeting from a free slot |
| `GET` | `/api/v1/meetings/{meetingId}` | Get meeting details |
| `GET` | `/api/v1/users/{userId}/meetings?from=&to=` | Get user's meetings |
| `DELETE` | `/api/v1/meetings/{meetingId}` | Cancel a meeting |

#### Availability

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/v1/availability?userIds=&from=&to=` | Aggregated availability for multiple users |

### Example Usage (cURL)

```bash
# 1. Create users
curl -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"name": "Alice", "email": "alice@example.com"}'

curl -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"name": "Bob", "email": "bob@example.com"}'

# 2. Create a time slot for Alice (use Alice's userId from step 1)
curl -X POST http://localhost:8080/api/v1/users/{aliceId}/slots \
  -H "Content-Type: application/json" \
  -d '{"startTime": "2026-03-15T09:00:00", "endTime": "2026-03-15T10:00:00"}'

# 3. Book a meeting (use slotId from step 2, Alice as organizer, Bob as participant)
curl -X POST http://localhost:8080/api/v1/meetings \
  -H "Content-Type: application/json" \
  -d '{
    "slotId": "{slotId}",
    "organizerId": "{aliceId}",
    "title": "Sprint Planning",
    "description": "Bi-weekly sprint planning session",
    "participantIds": ["{bobId}"]
  }'

# 4. Query availability for both users
curl "http://localhost:8080/api/v1/availability?userIds={aliceId},{bobId}&from=2026-03-15T00:00:00&to=2026-03-15T23:59:59"

# 5. Query Alice's meetings
curl "http://localhost:8080/api/v1/users/{aliceId}/meetings?from=2026-03-15T00:00:00&to=2026-03-15T23:59:59"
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
| `MeetingServiceTest` | Booking logic, double-booking prevention |
| `TimeSlotIntegrationTest` | Full CRUD via REST API + PostgreSQL |
| `MeetingIntegrationTest` | Full meeting lifecycle: create → book → query → cancel |
| `ConcurrentBookingTest` | 10 threads competing to book the same slot (only 1 succeeds) |

## Metrics & Monitoring

Spring Actuator endpoints available at:

| Endpoint | Description |
|----------|-------------|
| `/actuator/health` | Application health check |
| `/actuator/metrics` | Application metrics |
| `/actuator/info` | Application info |

## Tech Stack

- **Java 21** with Records, Pattern Matching
- **Spring Boot 4.0** (Web MVC, Data JPA, Validation, Actuator)
- **PostgreSQL 17** with Flyway migrations
- **Testcontainers** for integration testing
- **springdoc-openapi** for Swagger/OpenAPI documentation
- **Docker & Docker Compose** for containerized deployment

## Project Structure

```
src/main/java/com/example/doodle/
├── DoodleApplication.java          # Entry point
├── config/                         # Configuration (OpenAPI)
├── controller/                     # REST controllers
│   ├── UserController.java
│   ├── TimeSlotController.java
│   └── MeetingController.java
├── domain/                         # JPA entities (DDD aggregates)
│   ├── User.java
│   ├── Calendar.java
│   ├── TimeSlot.java
│   └── Meeting.java
├── dto/                            # Request/Response DTOs (Records)
├── exception/                      # Custom exceptions + Global handler
├── repository/                     # Spring Data JPA repositories
└── service/                        # Business logic layer
    ├── UserService.java
    ├── TimeSlotService.java
    └── MeetingService.java
```

## Scalability Considerations

- **Optimistic locking** on TimeSlot prevents double-booking without pessimistic locks
- **Database indexes** on `(calendar_id, start_time, end_time)` and `(calendar_id, is_busy)` for fast queries
- **Connection pooling** via HikariCP (20 max connections configurable)
- **Read-only transactions** for query operations to optimize database resource usage
- **Batch user lookups** (`findAllByIdIn`) to avoid N+1 queries for participants

### Future Improvements

- **Redis caching** for aggregated availability queries (high-traffic endpoint)
- **Pagination** for slot/meeting listing endpoints
- **Event-driven notifications** via message queue (Kafka/RabbitMQ) for meeting invitations
- **Rate limiting** to protect against abuse
- **Authentication/Authorization** (Spring Security + JWT)

