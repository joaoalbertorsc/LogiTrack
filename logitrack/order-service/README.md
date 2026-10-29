# order-service

Creates, queries, cancels and progresses orders, and publishes the order events that drive the rest of the system.

| | |
|---|---|
| Port | `8083` |
| Swagger UI | http://localhost:8083/swagger-ui.html |
| Database | PostgreSQL `orderdb` |
| Kafka | produces `order-created`, `order-status-changed`; consumes `delivery-assigned` |

## Order lifecycle

```
              ┌──────────────► CANCELADO   (only while the order is CRIADO)
              │
 CRIADO ──► COLETADO ──► EM_ROTA ──► ENTREGUE
```

| From | Allowed next status |
|---|---|
| `CRIADO` | `COLETADO`, `CANCELADO` |
| `COLETADO` | `EM_ROTA` |
| `EM_ROTA` | `ENTREGUE` |
| `ENTREGUE`, `CANCELADO` | none (terminal) |

Any other transition answers **`409 Conflict`** (for example `CRIADO → EM_ROTA`, or cancelling an order that was already collected). The rule lives in `OrderStatus.canTransitionTo` and is enforced by `Order.transitionTo`, so no code path can skip it. `CANCELADO` is not part of the delivery sequence, so it is reached through the dedicated cancel endpoint only.

## API

| Method | Path | Who | Description |
|---|---|---|---|
| `POST` | `/api/orders` | `CLIENTE`, `ADMIN` | Creates an order (`201` + `Location`). Publishes `order-created`. |
| `GET` | `/api/orders` | any role | Lists the orders the caller may see: all for `ADMIN`, own for `CLIENTE`, assigned for `ENTREGADOR`. Filters: `status`, `page`, `size`, `sort`. |
| `GET` | `/api/orders/{id}` | `ADMIN`, its customer, its assigned courier | One order (`403` for anyone else). |
| `PATCH` | `/api/orders/{id}/status` | assigned `ENTREGADOR`, `ADMIN` | Advances the status: `{"status": "COLETADO"}`. |
| `POST` | `/api/orders/{id}/cancel` | its `CLIENTE`, `ADMIN` | Cancels an order that is still `CRIADO`. |

Request body of `POST /api/orders`:

```json
{
  "description": "Box of books",
  "pickupAddress": "Rua A, 10",
  "deliveryAddress": "Rua B, 20",
  "recipientName": "Maria"
}
```

## Events

| Topic | Direction | Key | Sent when |
|---|---|---|---|
| `order-created` | produces | `orderId` | an order is created |
| `order-status-changed` | produces | `orderId` | any status change, including cancellation |
| `delivery-assigned` | consumes | `orderId` | the delivery-service picked a courier; the order stores `courierId` |

Events are JSON strings. Producing happens **after the database commit** (`TransactionSynchronization.afterCommit`), so consumers never hear about an order that was rolled back. The consumer is idempotent and ignores assignments for orders that are already closed.

`order-created` example:

```json
{
  "eventId": "0b9f0c0e-2a7d-4b0e-9a56-5f6e3a1b7c11",
  "occurredAt": "2026-01-01T10:00:00Z",
  "orderId": "7d1d0a56-...",
  "customerId": "41c7e6d0-...",
  "description": "Box of books",
  "pickupAddress": "Rua A, 10",
  "deliveryAddress": "Rua B, 20"
}
```

## Configuration

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8083` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/orderdb` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `logitrack` / `logitrack` | database credentials |
| `JWT_SECRET` | dev value | HS256 secret shared by all services |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` | Kafka brokers (`kafka:9092` inside Docker) |

## Layout

```
src/main/java/com/logitrack/order
├── controller   OrderController
├── service      OrderService
├── repository   OrderRepository
├── entity       Order, OrderStatus
├── dto          CreateOrderRequest, UpdateStatusRequest, OrderResponse, ApiError
├── event        OrderCreatedEvent, OrderStatusChangedEvent, DeliveryAssignedEvent
├── messaging    KafkaTopics, OrderEventPublisher, DeliveryAssignedListener
├── config       SecurityConfig, KafkaConfig, OpenApiConfig, WebConfig, JwtProperties
├── security     AuthenticatedUser, Role, JSON 401/403 handlers
└── exception    GlobalExceptionHandler and domain exceptions
```

## Run and test

```bash
mvn test
docker build -t order-service .
```

`OrderServiceTest` (31 cases, Mockito) covers creation, access rules, every allowed and rejected transition, cancellation and courier assignment. `OrderStatusTest` checks the full transition matrix, `OrderEventPublisherTest` checks topics, keys, payloads and the send-after-commit behaviour, and `OrderControllerSecurityTest` proves the `401` / `403` / `409` HTTP contract.
