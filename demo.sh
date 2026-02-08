#!/bin/bash
# ============================================================
# Mini Doodle — Demo Script
# Demonstrates the full API workflow including JWT Auth,
# Time Slots, Meetings, RabbitMQ Notifications, and Caching.
#
# Usage: ./demo.sh [BASE_URL]
# Default: http://localhost:8080
# ============================================================

set -e

BASE_URL="${1:-http://localhost:8080}"
GREEN='\033[0;32m'
BLUE='\033[0;34m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

header() { echo -e "\n${BLUE}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"; echo -e "${BLUE}  $1${NC}"; echo -e "${BLUE}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"; }
ok()     { echo -e "${GREEN}✅ $1${NC}"; }
info()   { echo -e "${YELLOW}   $1${NC}"; }
fail()   { echo -e "${RED}❌ $1${NC}"; }

# Extract JSON values using grep/sed (no jq dependency)
json_val() { echo "$1" | grep -o "\"$2\":\"[^\"]*\"" | head -1 | cut -d'"' -f4; }

echo ""
echo -e "${GREEN}╔══════════════════════════════════════════════════╗${NC}"
echo -e "${GREEN}║       Mini Doodle — API Demo Script              ║${NC}"
echo -e "${GREEN}║       Meeting Scheduling Platform                ║${NC}"
echo -e "${GREEN}╚══════════════════════════════════════════════════╝${NC}"
echo ""
echo "Base URL: $BASE_URL"

# ---- Wait for app to be ready ----
header "Waiting for application to start..."
for i in $(seq 1 30); do
    if curl -sf "$BASE_URL/actuator/health" > /dev/null 2>&1; then
        ok "Application is ready!"
        break
    fi
    if [ "$i" -eq 30 ]; then
        fail "Application did not start within 60 seconds"
        echo "Make sure to run: docker-compose up --build"
        exit 1
    fi
    echo -n "."
    sleep 2
done

# ---- Step 1: Register Alice ----
header "Step 1: Register user 'Alice' (JWT Authentication)"
ALICE=$(curl -sf -X POST "$BASE_URL/api/v1/auth/register" \
    -H "Content-Type: application/json" \
    -d '{"name":"Alice Johnson","email":"alice@example.com","password":"secret123"}')
echo "$ALICE"
TOKEN=$(json_val "$ALICE" "token")
ALICE_ID=$(json_val "$ALICE" "userId")
ok "Alice registered — ID: $ALICE_ID"
info "JWT Token: ${TOKEN:0:40}..."

# ---- Step 2: Register Bob ----
header "Step 2: Register user 'Bob'"
BOB=$(curl -sf -X POST "$BASE_URL/api/v1/auth/register" \
    -H "Content-Type: application/json" \
    -d '{"name":"Bob Smith","email":"bob@example.com","password":"secret456"}')
BOB_ID=$(json_val "$BOB" "userId")
ok "Bob registered — ID: $BOB_ID"

# ---- Step 3: Create Time Slots ----
header "Step 3: Create time slots for Alice"
SLOT1=$(curl -sf -X POST "$BASE_URL/api/v1/users/$ALICE_ID/slots" \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer $TOKEN" \
    -d '{"startTime":"2026-06-15T09:00:00","endTime":"2026-06-15T10:00:00"}')
SLOT1_ID=$(json_val "$SLOT1" "id")
ok "Slot 1 created: 09:00-10:00 — ID: $SLOT1_ID"

SLOT2=$(curl -sf -X POST "$BASE_URL/api/v1/users/$ALICE_ID/slots" \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer $TOKEN" \
    -d '{"startTime":"2026-06-15T11:00:00","endTime":"2026-06-15T12:00:00"}')
SLOT2_ID=$(json_val "$SLOT2" "id")
ok "Slot 2 created: 11:00-12:00 — ID: $SLOT2_ID"

# ---- Step 4: List Slots (Pagination) ----
header "Step 4: List Alice's slots (paginated)"
SLOTS=$(curl -sf "$BASE_URL/api/v1/users/$ALICE_ID/slots?from=2026-06-15T00:00:00&to=2026-06-15T23:59:59&page=0&size=5" \
    -H "Authorization: Bearer $TOKEN")
echo "$SLOTS"
ok "Slots listed with pagination"

# ---- Step 5: Book Meeting ----
header "Step 5: Book a meeting (event published to RabbitMQ)"
MEETING=$(curl -sf -X POST "$BASE_URL/api/v1/meetings" \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer $TOKEN" \
    -d "{\"slotId\":\"$SLOT1_ID\",\"organizerId\":\"$ALICE_ID\",\"title\":\"Sprint Planning\",\"description\":\"Bi-weekly sprint planning session\",\"participantIds\":[\"$BOB_ID\"]}")
MEETING_ID=$(json_val "$MEETING" "id")
echo "$MEETING"
ok "Meeting booked — ID: $MEETING_ID"
info "📧 Meeting invitation event published to RabbitMQ!"

# ---- Step 6: Verify RabbitMQ Notifications ----
header "Step 6: Check RabbitMQ notification events (messaging)"
sleep 1
NOTIFS=$(curl -sf "$BASE_URL/api/v1/notifications" \
    -H "Authorization: Bearer $TOKEN")
echo "$NOTIFS"
ok "Notification events received from RabbitMQ"

# ---- Step 7: Attempt Double Booking ----
header "Step 7: Attempt double-booking (should fail with 409)"
HTTP_CODE=$(curl -s -o /tmp/doodle_double.json -w "%{http_code}" -X POST "$BASE_URL/api/v1/meetings" \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer $TOKEN" \
    -d "{\"slotId\":\"$SLOT1_ID\",\"organizerId\":\"$ALICE_ID\",\"title\":\"Duplicate\",\"description\":\"Should fail\",\"participantIds\":[\"$BOB_ID\"]}")
cat /tmp/doodle_double.json
echo ""
if [ "$HTTP_CODE" = "409" ]; then
    ok "Double-booking correctly rejected with HTTP 409 Conflict"
else
    fail "Expected HTTP 409 but got $HTTP_CODE"
fi

# ---- Step 8: Query Availability (Redis Cached) ----
header "Step 8: Query aggregated availability (cached in Redis)"
AVAIL=$(curl -sf "$BASE_URL/api/v1/availability?userIds=$ALICE_ID,$BOB_ID&from=2026-06-15T00:00:00&to=2026-06-15T23:59:59" \
    -H "Authorization: Bearer $TOKEN")
echo "$AVAIL"
ok "Availability query returned (cached in Redis for 30s)"

# ---- Step 9: Cancel Meeting ----
header "Step 9: Cancel meeting (slot freed, cancellation event sent)"
curl -sf -X DELETE "$BASE_URL/api/v1/meetings/$MEETING_ID" \
    -H "Authorization: Bearer $TOKEN"
ok "Meeting cancelled — slot freed"
info "📧 Meeting cancellation event published to RabbitMQ!"

# ---- Step 10: Verify Cancellation Notification ----
header "Step 10: Verify cancellation notification"
sleep 1
NOTIFS2=$(curl -sf "$BASE_URL/api/v1/notifications" \
    -H "Authorization: Bearer $TOKEN")
echo "$NOTIFS2"
ok "Cancellation notification received from RabbitMQ"

# ---- Step 11: Health & Metrics ----
header "Step 11: Health check & metrics"
HEALTH=$(curl -sf "$BASE_URL/actuator/health")
echo "$HEALTH"
ok "Application healthy"

echo ""
echo -e "${GREEN}╔══════════════════════════════════════════════════╗${NC}"
echo -e "${GREEN}║              Demo Complete!                       ║${NC}"
echo -e "${GREEN}╚══════════════════════════════════════════════════╝${NC}"
echo ""
echo -e "  🌐 Frontend UI:     ${BLUE}$BASE_URL${NC}"
echo -e "  📖 Swagger UI:      ${BLUE}$BASE_URL/swagger-ui.html${NC}"
echo -e "  ❤️  Health Check:    ${BLUE}$BASE_URL/actuator/health${NC}"
echo -e "  📊 Metrics:          ${BLUE}$BASE_URL/actuator/metrics${NC}"
echo -e "  🐰 RabbitMQ UI:     ${BLUE}http://localhost:15672${NC} (guest/guest)"
echo ""

# Cleanup
rm -f /tmp/doodle_double.json

