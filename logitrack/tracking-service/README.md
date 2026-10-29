# tracking-service

Keeps the history of every order, built from the events published by the other services and stored in **DynamoDB** (simulated by **LocalStack**).

| | |
|---|---|
| Port | `8085` |
| Swagger UI | http://localhost:8085/swagger-ui.html |
| Database | DynamoDB table `logitrack-tracking-events` (LocalStack, port `4566`) |
| Kafka | consumes `order-created`, `order-status-changed`, `delivery-assigned` |

## Why DynamoDB here

The tracking history is an append-only log with one access pattern: *"give me every event of this order, oldest first"*. That is a single-partition range query, which DynamoDB serves directly, and there are no joins or transactions across orders. The relational services keep PostgreSQL, where integrity constraints, transactions and row locking matter. LocalStack makes the AWS service available locally with the exact same SDK calls used against real AWS.

## Table design

| Attribute | Role | Value |
|---|---|---|
| `orderId` | partition key | order UUID |
| `sortKey` | sort key | `2026-01-01T10:00:00.250Z#<eventId>` (fixed-width UTC timestamp + event id) |
| `eventId`, `eventType` | | `ORDER_CREATED`, `ORDER_STATUS_CHANGED` or `DELIVERY_ASSIGNED` |
| `customerId`, `courierId` | | used for access control |
| `previousStatus`, `newStatus`, `description` | | what happened |
| `occurredAt`, `recordedAt` | | event time and ingestion time |

* The fixed-width timestamp makes the sort order chronological.
* The key is derived from the event, so a **redelivered Kafka message overwrites itself** instead of creating a duplicate (idempotent consumer).
* The table is created on startup if it does not exist (`PAY_PER_REQUEST`), retrying while LocalStack is still booting, and before the Kafka listeners start.

## API

| Method | Path | Who | Description |
|---|---|---|---|
| `GET` | `/api/tracking/{orderId}` | `ADMIN`: any order · `CLIENTE`: orders they placed · `ENTREGADOR`: orders assigned to them | History of the order, oldest first, plus `currentStatus`. `404` when there is no history, `403` for other users' orders. |

```json
{
  "orderId": "7d1d0a56-...",
  "currentStatus": "COLETADO",
  "events": [
    {"eventId": "...", "type": "ORDER_CREATED", "description": "Order created: Rua A, 10 -> Rua B, 20",
     "previousStatus": null, "newStatus": "CRIADO", "courierId": null, "occurredAt": "2026-01-01T10:00:00Z"},
    {"eventId": "...", "type": "DELIVERY_ASSIGNED", "description": "Courier assigned to the order",
     "previousStatus": null, "newStatus": null, "courierId": "5a3c...", "occurredAt": "2026-01-01T10:00:01Z"},
    {"eventId": "...", "type": "ORDER_STATUS_CHANGED", "description": "Status changed from CRIADO to COLETADO",
     "previousStatus": "CRIADO", "newStatus": "COLETADO", "courierId": "5a3c...", "occurredAt": "2026-01-01T10:05:00Z"}
  ]
}
```

## Inspecting the data in LocalStack

```bash
aws --endpoint-url=http://localhost:4566 --region us-east-1 dynamodb list-tables
aws --endpoint-url=http://localhost:4566 --region us-east-1 dynamodb scan --table-name logitrack-tracking-events
```

(Use any dummy credentials, e.g. `AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test`.) No AWS CLI? `curl http://localhost:4566/_localstack/health` shows the DynamoDB service is running.

## Configuration

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8085` | HTTP port |
| `JWT_SECRET` | dev value | HS256 secret shared by all services |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` | Kafka brokers (`kafka:9092` inside Docker) |
| `DYNAMODB_ENDPOINT` | `http://localhost:4566` | LocalStack; leave empty to use real AWS |
| `AWS_REGION` | `us-east-1` | region |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | `test` / `test` | dummy credentials for LocalStack |
| `TRACKING_TABLE_NAME` | `logitrack-tracking-events` | DynamoDB table |

LocalStack's community edition does not persist data, so the history is lost when the LocalStack container is removed. Orders in PostgreSQL survive.

## Layout

```
src/main/java/com/logitrack/tracking
├── controller   TrackingController
├── service      TrackingService
├── repository   TrackingEventRepository (DynamoDB Enhanced Client)
├── entity       TrackingEvent (@DynamoDbBean), TrackingEventType
├── dto          TrackingHistoryResponse, TrackingEventResponse, ApiError
├── event        OrderCreatedEvent, OrderStatusChangedEvent, DeliveryAssignedEvent
├── messaging    KafkaTopics, TrackingEventListener
├── config       DynamoDbConfig, DynamoTableInitializer, SecurityConfig, KafkaConfig, OpenApiConfig, properties
├── security     AuthenticatedUser, Role, JSON 401/403 handlers
└── exception    GlobalExceptionHandler and domain exceptions
```

## Run and test

```bash
mvn test
docker build -t tracking-service .
```

`TrackingServiceTest` (Mockito) covers recording each event type, idempotent keys, ordering, and the per-role access rules; `DynamoTableInitializerTest` covers table creation and retries; `TrackingEventListenerTest` covers the Kafka entry points; `TrackingControllerSecurityTest` proves the `401` / `403` contract.
