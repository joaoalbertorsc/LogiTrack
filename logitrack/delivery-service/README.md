# delivery-service

Manages couriers and assigns them to orders, reacting to Kafka events.

| | |
|---|---|
| Port | `8084` |
| Swagger UI | http://localhost:8084/swagger-ui.html |
| Database | PostgreSQL `deliverydb` |
| Kafka | consumes `order-created`, `order-status-changed`; produces `delivery-assigned` |

## How assignment works

1. A courier (`ENTREGADOR`) goes online with `PUT /api/couriers/me/availability`. The first call registers the courier; the id is the user id from the JWT.
2. The order-service publishes **`order-created`**. The delivery-service stores a `Delivery` (`PENDING_ASSIGNMENT`) and tries to assign it right away.
3. The chosen courier is the **available courier with the fewest open deliveries**; ties go to the one that has waited longest. A courier carries at most `COURIER_MAX_ACTIVE_DELIVERIES` (default 3) deliveries.
4. On success the delivery becomes `ASSIGNED` and **`delivery-assigned`** is published (the order-service stores the courier, the tracking-service records it).
5. When nobody has capacity, the delivery waits. It is assigned (oldest first) as soon as a courier goes online or an order is delivered/cancelled and frees a slot.
6. **`order-status-changed`** with `ENTREGUE` completes the delivery, with `CANCELADO` cancels it; in both cases the courier's slot is released.

Safety nets:

* Redelivered `order-created` events are ignored (`order_id` is unique).
* A cancellation that arrives *before* its `order-created` (different topics, no ordering guarantee) leaves a cancelled marker, so the late creation event never assigns a courier to a cancelled order.
* Courier rows are locked (`SELECT ... FOR UPDATE`) while assigning, so two assignments cannot overbook a courier.

```
              ┌──────────────► CANCELLED
PENDING_ASSIGNMENT ──► ASSIGNED ──► COMPLETED
```

## API

| Method | Path | Who | Description |
|---|---|---|---|
| `PUT` | `/api/couriers/me/availability` | `ENTREGADOR` | `{"available": true}` goes online (registering the courier if needed) and picks up waiting deliveries; `false` goes offline. |
| `GET` | `/api/couriers/me` | `ENTREGADOR` | The caller's courier state (`status`, `activeDeliveries`). |
| `GET` | `/api/couriers` | `ADMIN` | Paginated list of couriers. |
| `GET` | `/api/deliveries` | `ADMIN`, `ENTREGADOR` | Deliveries (all for `ADMIN`, own for `ENTREGADOR`). Filters: `status`, `page`, `size`, `sort`. |
| `GET` | `/api/deliveries/order/{orderId}` | `ADMIN`, assigned `ENTREGADOR` | The delivery of one order. |

## Events

| Topic | Direction | Effect |
|---|---|---|
| `order-created` | consumes | creates the delivery and assigns a courier |
| `order-status-changed` | consumes | `ENTREGUE` / `CANCELADO` close the delivery and free the courier; other statuses are ignored |
| `delivery-assigned` | produces | published after the assignment is committed, key = `orderId` |

Consumed events are read as plain JSON with unknown fields ignored (tolerant reader), and statuses are strings, so the order-service can evolve without breaking this service.

## Configuration

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8084` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/deliverydb` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `logitrack` / `logitrack` | database credentials |
| `JWT_SECRET` | dev value | HS256 secret shared by all services |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` | Kafka brokers (`kafka:9092` inside Docker) |
| `COURIER_MAX_ACTIVE_DELIVERIES` | `3` | open deliveries per courier |

## Layout

```
src/main/java/com/logitrack/delivery
├── controller   CourierController, DeliveryController
├── service      DeliveryService, CourierService
├── repository   CourierRepository, DeliveryRepository
├── entity       Courier, CourierStatus, Delivery, DeliveryStatus
├── dto          AvailabilityRequest, CourierResponse, DeliveryResponse, ApiError
├── event        OrderCreatedEvent, OrderStatusChangedEvent, DeliveryAssignedEvent
├── messaging    KafkaTopics, OrderEventListener, DeliveryEventPublisher
├── config       SecurityConfig, KafkaConfig, OpenApiConfig, AppConfig, JwtProperties, DeliveryProperties
├── security     AuthenticatedUser, Role, JSON 401/403 handlers
└── exception    GlobalExceptionHandler and domain exceptions
```

## Run and test

```bash
mvn test
docker build -t delivery-service .
```

`DeliveryServiceTest` (Mockito) covers assignment, pending deliveries, courier release, duplicate and out-of-order events and the access rules; `CourierServiceTest` covers going online/offline; `OrderEventListenerTest` and `DeliveryEventPublisherTest` cover the Kafka edges; `DeliveryControllersSecurityTest` proves the `401` / `403` contract.
