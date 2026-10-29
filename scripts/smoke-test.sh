#!/usr/bin/env bash
# End-to-end smoke test for a running LogiTrack stack (docker compose up --build).
#
# It exercises the whole flow through the public APIs: authentication, RBAC (401/403), order creation, the
# Kafka-driven courier assignment, the status transitions, cancellation and the DynamoDB-backed tracking history.
#
# Requirements: bash and curl. Override the URLs/credentials with environment variables if needed.
set -uo pipefail

AUTH_URL=${AUTH_URL:-http://localhost:8081}
USER_URL=${USER_URL:-http://localhost:8082}
ORDER_URL=${ORDER_URL:-http://localhost:8083}
DELIVERY_URL=${DELIVERY_URL:-http://localhost:8084}
TRACKING_URL=${TRACKING_URL:-http://localhost:8085}
ADMIN_EMAIL=${ADMIN_EMAIL:-admin@logitrack.com}
ADMIN_PASSWORD=${ADMIN_PASSWORD:-Admin@123}

RUN_ID=$(date +%s)
CLIENT_EMAIL="client.${RUN_ID}@logitrack.test"
COURIER_EMAIL="courier.${RUN_ID}@logitrack.test"
PASSWORD="Secret@123"

STATUS=""
BODY=""
FAILURES=0

# call METHOD URL [TOKEN] [JSON_BODY] -> sets STATUS and BODY
call() {
  local method=$1 url=$2 token=${3:-} data=${4:-}
  local args=(-s -w $'\n%{http_code}' -X "$method" "$url" -H 'Content-Type: application/json')
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$data" ]] && args+=(-d "$data")
  local response
  response=$(curl "${args[@]}")
  STATUS=${response##*$'\n'}
  BODY=${response%$'\n'*}
}

# json_field NAME -> first string value of "NAME" in $BODY
json_field() {
  printf '%s' "$BODY" | sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p" | head -n1
}

check() { # DESCRIPTION EXPECTED_STATUS
  if [[ "$STATUS" == "$2" ]]; then
    echo "  [ok]   $1 -> $STATUS"
  else
    echo "  [FAIL] $1 -> expected $2 but got $STATUS: $BODY"
    FAILURES=$((FAILURES + 1))
  fi
}

check_contains() { # DESCRIPTION NEEDLE
  if [[ "$BODY" == *"$2"* ]]; then
    echo "  [ok]   $1"
  else
    echo "  [FAIL] $1 (missing '$2'): $BODY"
    FAILURES=$((FAILURES + 1))
  fi
}

TOKEN=""
# login EMAIL PASSWORD -> sets STATUS, BODY and TOKEN (not run in a subshell, so STATUS stays visible to check)
login() {
  call POST "$AUTH_URL/api/auth/login" "" "{\"email\":\"$1\",\"password\":\"$2\"}"
  TOKEN=$(json_field accessToken)
}

# wait_for DESCRIPTION COMMAND... -> retries for ~30s until the command succeeds
wait_for() {
  local description=$1
  shift
  for _ in $(seq 1 30); do
    if "$@"; then
      echo "  [ok]   $description"
      return 0
    fi
    sleep 1
  done
  echo "  [FAIL] $description (timed out)"
  FAILURES=$((FAILURES + 1))
  return 1
}

echo "== Authentication"
login "$ADMIN_EMAIL" "$ADMIN_PASSWORD"
ADMIN_TOKEN=$TOKEN
check "admin login" 200
[[ -z "$ADMIN_TOKEN" ]] && { echo "Cannot continue without an admin token. Is the stack up?"; exit 1; }

call POST "$AUTH_URL/api/auth/login" "" "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"wrong-password\"}"
check "login with a wrong password is rejected" 401

call GET "$ORDER_URL/api/orders"
check "request without a token is rejected" 401

call GET "$ORDER_URL/api/orders" "not.a.valid.jwt"
check "request with a garbage token is rejected" 401

echo "== Users and roles"
call POST "$USER_URL/api/users/register" "" "{\"name\":\"Test Client\",\"email\":\"$CLIENT_EMAIL\",\"password\":\"$PASSWORD\"}"
check "client self-registration" 201
login "$CLIENT_EMAIL" "$PASSWORD"
CLIENT_TOKEN=$TOKEN
check "client login" 200

call GET "$USER_URL/api/users" "$CLIENT_TOKEN"
check "client cannot list users (403)" 403

call POST "$USER_URL/api/users" "$ADMIN_TOKEN" \
  "{\"name\":\"Test Courier\",\"email\":\"$COURIER_EMAIL\",\"password\":\"$PASSWORD\",\"role\":\"ENTREGADOR\"}"
check "admin creates a courier account" 201
COURIER_ID=$(json_field id)
login "$COURIER_EMAIL" "$PASSWORD"
COURIER_TOKEN=$TOKEN
check "courier login" 200

call POST "$ORDER_URL/api/orders" "$COURIER_TOKEN" \
  '{"description":"x","pickupAddress":"x","deliveryAddress":"x","recipientName":"x"}'
check "courier cannot create orders (403)" 403

echo "== Courier goes online"
call PUT "$DELIVERY_URL/api/couriers/me/availability" "$COURIER_TOKEN" '{"available":true}'
check "courier goes online" 200

echo "== Order lifecycle"
call POST "$ORDER_URL/api/orders" "$CLIENT_TOKEN" \
  '{"description":"Box of books","pickupAddress":"Rua A, 10","deliveryAddress":"Rua B, 20","recipientName":"Maria"}'
check "client creates an order" 201
ORDER_ID=$(json_field id)
check_contains "order starts as CRIADO" '"status":"CRIADO"'

order_has_courier() {
  call GET "$ORDER_URL/api/orders/$ORDER_ID" "$CLIENT_TOKEN"
  [[ "$BODY" == *"\"courierId\":\"$COURIER_ID\""* ]]
}
if ! wait_for "Kafka flow assigned the courier to the order (order-created -> delivery-assigned)" order_has_courier; then
  echo "         hint: another courier may be online (for example left over from an aborted run) and was"
  echo "         chosen instead; put it offline or reset the data with 'docker compose down -v'."
fi

call PATCH "$ORDER_URL/api/orders/$ORDER_ID/status" "$COURIER_TOKEN" '{"status":"EM_ROTA"}'
check "skipping COLETADO is rejected (409)" 409

call PATCH "$ORDER_URL/api/orders/$ORDER_ID/status" "$CLIENT_TOKEN" '{"status":"COLETADO"}'
check "client cannot change the status (403)" 403

call PATCH "$ORDER_URL/api/orders/$ORDER_ID/status" "$COURIER_TOKEN" '{"status":"COLETADO"}'
check "CRIADO -> COLETADO" 200
call PATCH "$ORDER_URL/api/orders/$ORDER_ID/status" "$COURIER_TOKEN" '{"status":"EM_ROTA"}'
check "COLETADO -> EM_ROTA" 200

call POST "$ORDER_URL/api/orders/$ORDER_ID/cancel" "$CLIENT_TOKEN"
check "an order already on its way cannot be cancelled (409)" 409

call PATCH "$ORDER_URL/api/orders/$ORDER_ID/status" "$COURIER_TOKEN" '{"status":"ENTREGUE"}'
check "EM_ROTA -> ENTREGUE" 200

echo "== Cancellation"
call POST "$ORDER_URL/api/orders" "$CLIENT_TOKEN" \
  '{"description":"Cancelled box","pickupAddress":"Rua C, 30","deliveryAddress":"Rua D, 40","recipientName":"Joao"}'
check "client creates a second order" 201
SECOND_ORDER_ID=$(json_field id)
call POST "$ORDER_URL/api/orders/$SECOND_ORDER_ID/cancel" "$CLIENT_TOKEN"
check "client cancels the second order" 200
check_contains "order is CANCELADO" '"status":"CANCELADO"'
call POST "$ORDER_URL/api/orders/$SECOND_ORDER_ID/cancel" "$CLIENT_TOKEN"
check "cancelling twice is rejected (409)" 409

echo "== Tracking history (DynamoDB on LocalStack)"
tracking_is_complete() {
  call GET "$TRACKING_URL/api/tracking/$ORDER_ID" "$CLIENT_TOKEN"
  [[ "$STATUS" == "200" && "$BODY" == *'"currentStatus":"ENTREGUE"'* ]]
}
wait_for "tracking-service stored the full history" tracking_is_complete
check_contains "history has ORDER_CREATED" 'ORDER_CREATED'
check_contains "history has DELIVERY_ASSIGNED" 'DELIVERY_ASSIGNED'
STATUS_EVENTS=$(printf '%s' "$BODY" | grep -o 'ORDER_STATUS_CHANGED' | wc -l | tr -d ' ')
if [[ "$STATUS_EVENTS" == "3" ]]; then
  echo "  [ok]   history has the 3 status changes"
else
  echo "  [FAIL] expected 3 ORDER_STATUS_CHANGED entries, found $STATUS_EVENTS"
  FAILURES=$((FAILURES + 1))
fi

call GET "$TRACKING_URL/api/tracking/$ORDER_ID" "$ADMIN_TOKEN"
check "admin can read any history" 200

echo "== Courier capacity is released"
courier_is_free() {
  call GET "$DELIVERY_URL/api/couriers/me" "$COURIER_TOKEN"
  [[ "$BODY" == *'"activeDeliveries":0'* ]]
}
wait_for "delivered/cancelled orders freed the courier" courier_is_free

echo "== Cleanup"
# Leaving the test courier online would make it compete with the couriers of the next run.
call PUT "$DELIVERY_URL/api/couriers/me/availability" "$COURIER_TOKEN" '{"available":false}'
check "test courier goes offline" 200

echo
if [[ "$FAILURES" -eq 0 ]]; then
  echo "All checks passed."
else
  echo "$FAILURES check(s) failed."
  exit 1
fi
