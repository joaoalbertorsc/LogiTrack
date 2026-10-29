# LogiTrack

A delivery tracking system split into five Spring Boot microservices that talk through REST and Apache Kafka, secured with JWT and role-based access control (RBAC), backed by PostgreSQL and DynamoDB (simulated with LocalStack), and started with a single `docker compose up`.

> Português: [README.pt-BR.md](README.pt-BR.md)

## Table of contents

1. [Architecture](#architecture)
2. [Quick start](#quick-start)
3. [Ports and URLs](#ports-and-urls)
4. [Try it](#try-it)
5. [Kafka events](#kafka-events)
6. [Data stores and why](#data-stores-and-why)
7. [Security](#security)
8. [Order lifecycle](#order-lifecycle)
9. [Tests](#tests)
10. [Running a service outside Docker](#running-a-service-outside-docker)
11. [Configuration](#configuration)
12. [Troubleshooting](#troubleshooting)
13. [Design decisions and known limitations](#design-decisions-and-known-limitations)
14. [Repository layout](#repository-layout)

## Architecture

```mermaid
flowchart LR
    client([Client / Swagger UI])

    subgraph LogiTrack
        auth["auth-service<br/>:8081"]
        user["user-service<br/>:8082"]
        order["order-service<br/>:8083"]
        delivery["delivery-service<br/>:8084"]
        tracking["tracking-service<br/>:8085"]
    end

    pg[("PostgreSQL<br/>authdb · userdb<br/>orderdb · deliverydb")]
    kafka{{"Apache Kafka"}}
    dynamo[("DynamoDB<br/>LocalStack")]

    client -- "login / refresh" --> auth
    client -- "JWT" --> user
    client -- "JWT" --> order
    client -- "JWT" --> delivery
    client -- "JWT" --> tracking

    auth -- "internal REST (API key)" --> user
    auth --> pg
    user --> pg
    order --> pg
    delivery --> pg

    order -- "order-created<br/>order-status-changed" --> kafka
    kafka -- "order-created<br/>order-status-changed" --> delivery
    delivery -- "delivery-assigned" --> kafka
    kafka -- "delivery-assigned" --> order
    kafka -- "all three topics" --> tracking
    tracking --> dynamo
```

| Service | Responsibility | Port | Data store |
|---|---|---|---|
| [`auth-service`](logitrack/auth-service) | Verifies credentials (through the user-service), issues JWT access tokens and manages rotating refresh tokens. | 8081 | PostgreSQL `authdb` |
| [`user-service`](logitrack/user-service) | Owns users, passwords (BCrypt) and roles; registration; internal credential verification. | 8082 | PostgreSQL `userdb` |
| [`order-service`](logitrack/order-service) | Create, query and cancel orders; controls the status sequence; publishes order events. | 8083 | PostgreSQL `orderdb` |
| [`delivery-service`](logitrack/delivery-service) | Couriers and deliveries; consumes `order-created` to assign a courier; publishes `delivery-assigned`. | 8084 | PostgreSQL `deliverydb` |
| [`tracking-service`](logitrack/tracking-service) | Consumes every order event and serves the history of each order. | 8085 | DynamoDB (LocalStack) |

Each service is an independent Maven project with the layers `controller`, `service`, `repository`, `entity`, `dto` and `config` (plus `exception`, `security`, `event`/`messaging` and `client` where needed), its own `Dockerfile`, its own database and its own README. Services never share code or tables; they only share the JWT secret and the Kafka event contracts.

### What happens when an order is placed

```mermaid
sequenceDiagram
    autonumber
    actor C as CLIENTE
    actor E as ENTREGADOR
    participant O as order-service
    participant K as Kafka
    participant D as delivery-service
    participant T as tracking-service

    E->>D: PUT /api/couriers/me/availability {available:true}
    C->>O: POST /api/orders
    O->>O: save order (CRIADO)
    O-->>K: order-created
    K-->>D: order-created
    K-->>T: order-created
    D->>D: pick the least loaded available courier
    D-->>K: delivery-assigned
    K-->>O: delivery-assigned (order stores courierId)
    K-->>T: delivery-assigned
    E->>O: PATCH /api/orders/{id}/status COLETADO
    O-->>K: order-status-changed
    K-->>T: order-status-changed
    E->>O: PATCH ... EM_ROTA, then ENTREGUE
    O-->>K: order-status-changed
    K-->>D: order-status-changed (courier slot released)
    C->>T: GET /api/tracking/{orderId}
```

## Quick start

### Requirements

* Docker with Compose v2 (Docker Desktop on Windows/macOS, or Docker Engine + the compose plugin on Linux).
* About **4 GB of RAM available to Docker** (five JVMs, Kafka, PostgreSQL and LocalStack use roughly 2.5 GB when idle).
* Free host ports: `5432`, `4566`, `8081`-`8085`, `29092`. See [Troubleshooting](#troubleshooting) if one is taken.

Java and Maven are **not** needed to run the system; the images are built inside Docker.

### Run

```bash
git clone <this repository>
cd <this repository>
docker compose up --build
```

The first build downloads the Maven dependencies and takes a few minutes; later builds are cached. When every container reports `healthy` the system is ready:

```bash
docker compose ps
```

Startup order is handled for you: PostgreSQL, Kafka and LocalStack start first, then the user-service, then the auth-service, order-service, delivery-service and tracking-service.

### Default accounts

An administrator is created on the first start:

| E-mail | Password | Role |
|---|---|---|
| `admin@logitrack.com` | `Admin@123` | `ADMIN` |

Customers register themselves (`POST /api/users/register`); couriers are created by the administrator. **Change these defaults outside local development** (see [Configuration](#configuration)).

### Stop

```bash
docker compose down        # stop, keep the data
docker compose down -v     # stop and delete the PostgreSQL volume (start from scratch)
```

## Ports and URLs

| Component | Host port | URL |
|---|---|---|
| auth-service | 8081 | http://localhost:8081/swagger-ui.html |
| user-service | 8082 | http://localhost:8082/swagger-ui.html |
| order-service | 8083 | http://localhost:8083/swagger-ui.html |
| delivery-service | 8084 | http://localhost:8084/swagger-ui.html |
| tracking-service | 8085 | http://localhost:8085/swagger-ui.html |
| PostgreSQL | 5432 | user/password `logitrack`/`logitrack` (databases `authdb`, `userdb`, `orderdb`, `deliverydb`) |
| Kafka | 29092 | `localhost:29092` from your machine, `kafka:9092` between containers |
| LocalStack (DynamoDB) | 4566 | http://localhost:4566 |

Every service also exposes `/v3/api-docs` (OpenAPI JSON) and `/actuator/health`.

### Using Swagger UI

1. Open the auth-service Swagger UI, call `POST /api/auth/login` with the admin credentials and copy the `accessToken`.
2. Open any other service's Swagger UI, click **Authorize** and paste the token (without the `Bearer ` prefix). The same token works in all services.

## Try it

### Automated smoke test

With the stack running, this script walks through the whole flow (login, 401/403 checks, order creation, Kafka-driven courier assignment, every status transition, cancellation, tracking history in DynamoDB) and prints `[ok]`/`[FAIL]` for each step. It needs `bash` and `curl` (Git Bash on Windows works).

```bash
bash scripts/smoke-test.sh
```

### By hand with curl

```bash
# 1. Log in as the administrator
ADMIN_TOKEN=$(curl -s -X POST localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@logitrack.com","password":"Admin@123"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')

# 2. A customer registers and logs in
curl -s -X POST localhost:8082/api/users/register -H 'Content-Type: application/json' \
  -d '{"name":"Ana","email":"ana@example.com","password":"Secret@123"}'
CLIENT_TOKEN=$(curl -s -X POST localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"Secret@123"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')

# 3. The admin creates a courier, who logs in and goes online
curl -s -X POST localhost:8082/api/users -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Rui","email":"rui@example.com","password":"Secret@123","role":"ENTREGADOR"}'
COURIER_TOKEN=$(curl -s -X POST localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"rui@example.com","password":"Secret@123"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
curl -s -X PUT localhost:8084/api/couriers/me/availability -H "Authorization: Bearer $COURIER_TOKEN" \
  -H 'Content-Type: application/json' -d '{"available":true}'

# 4. The customer places an order
curl -s -X POST localhost:8083/api/orders -H "Authorization: Bearer $CLIENT_TOKEN" -H 'Content-Type: application/json' \
  -d '{"description":"Box of books","pickupAddress":"Rua A, 10","deliveryAddress":"Rua B, 20","recipientName":"Maria"}'
# -> note the "id"; a second later GET /api/orders/{id} shows the courierId assigned through Kafka

# 5. The courier moves the order forward
curl -s -X PATCH localhost:8083/api/orders/<ORDER_ID>/status -H "Authorization: Bearer $COURIER_TOKEN" \
  -H 'Content-Type: application/json' -d '{"status":"COLETADO"}'

# 6. The customer reads the history stored in DynamoDB
curl -s localhost:8085/api/tracking/<ORDER_ID> -H "Authorization: Bearer $CLIENT_TOKEN"
```

Things worth trying: calling an endpoint without a token (`401`), with the wrong role, e.g. a customer calling `GET /api/users` (`403`), skipping a status such as `CRIADO → EM_ROTA` (`409`), or cancelling an order that was already collected (`409`).

## Kafka events

Three topics (3 partitions each, keyed by `orderId` so the events of one order stay ordered), JSON payloads. Topics are created by the services on startup. Consumers use `auto-offset-reset=earliest` and retry a failing record three times before skipping it.

| Topic | Producer | Consumers | Meaning |
|---|---|---|---|
| **`order-created`** | order-service | delivery-service (assigns a courier), tracking-service | A new order was placed. |
| `order-status-changed` | order-service | delivery-service (frees the courier on `ENTREGUE`/`CANCELADO`), tracking-service | Any status transition, including cancellation. |
| `delivery-assigned` | delivery-service | order-service (stores `courierId`), tracking-service | A courier took over an order. |

All events carry `eventId` (UUID, used for idempotency), `occurredAt` (ISO-8601 UTC), `orderId` and `customerId`:

```jsonc
// order-created
{"eventId":"…","occurredAt":"2026-01-01T10:00:00Z","orderId":"…","customerId":"…",
 "description":"Box of books","pickupAddress":"Rua A, 10","deliveryAddress":"Rua B, 20"}

// order-status-changed
{"eventId":"…","occurredAt":"…","orderId":"…","customerId":"…","courierId":"…",
 "previousStatus":"CRIADO","newStatus":"COLETADO"}

// delivery-assigned
{"eventId":"…","occurredAt":"…","orderId":"…","customerId":"…","courierId":"…","deliveryId":"…"}
```

Reliability details:

* Producers send **after the database transaction commits**, so a rolled back order never produces an event; `acks=all` with an idempotent producer.
* Consumers are **idempotent** (unique `order_id` in the delivery-service, deterministic DynamoDB keys in the tracking-service) and tolerant readers (unknown JSON fields are ignored).
* The delivery-service also handles a cancellation that overtakes the matching `order-created` (the two topics have no relative ordering).

## Data stores and why

| Store | Used by | Why |
|---|---|---|
| **PostgreSQL** (one database per service, one container) | auth, user, order, delivery | Relational data with integrity rules: unique e-mails, foreign key between deliveries and couriers, optimistic locking on orders, row locking when assigning couriers, ACID transactions. Schemas are versioned with Flyway and only *validated* by Hibernate. |
| **DynamoDB** via **LocalStack** | tracking | Append-only event history with a single access pattern (all events of an order in time order): partition key `orderId`, sort key `timestamp#eventId`. No joins, flexible attributes, horizontally scalable, and an actual AWS service exercised through the AWS SDK. |

The SQL and NoSQL stores are never queried across services; each service reaches only its own data.

## Security

* **Authentication**: `POST /api/auth/login` returns an HS256-signed JWT (30 min) plus a rotating refresh token (7 days). All other services are stateless OAuth2 resource servers that validate signature, expiry and issuer with the shared `JWT_SECRET`. Missing, malformed, expired or forged tokens answer **`401`**.
* **Authorization (RBAC)**: roles `ADMIN`, `CLIENTE` and `ENTREGADOR` travel in the `roles` claim and are enforced with `@PreAuthorize` on the controllers plus ownership checks in the services. Authenticated callers without permission answer **`403`**.
* Error responses are JSON everywhere: `{timestamp, status, error, message, path, details[]}`.

| Capability | ADMIN | CLIENTE | ENTREGADOR | Anonymous |
|---|:-:|:-:|:-:|:-:|
| Log in / refresh / log out | ✔ | ✔ | ✔ | ✔ |
| Self-register | | | | ✔ (as CLIENTE) |
| Create users with any role, list users, change roles, deactivate | ✔ | | | |
| Read own account | ✔ | ✔ | ✔ | |
| Create an order | ✔ | ✔ | | |
| List / read orders | all | own | assigned to them | |
| Cancel an order (while `CRIADO`) | ✔ | own | | |
| Advance an order status | ✔ | | assigned to them | |
| Go online/offline, read own courier state | | | ✔ | |
| List couriers | ✔ | | | |
| List deliveries / read a delivery | all | | assigned to them | |
| Read an order's tracking history | all | own | assigned to them | |

The `/internal/**` endpoints of the user-service (used by the auth-service) are protected by a separate API key instead of a JWT and are not part of the public API.

## Order lifecycle

```
CRIADO ──► COLETADO ──► EM_ROTA ──► ENTREGUE
   └─────► CANCELADO
```

Only these transitions are accepted; everything else answers `409 Conflict`. The cancellation is only possible while the order is `CRIADO`. `ENTREGUE` and `CANCELADO` are terminal. The status names and the three roles come straight from the exercise specification, which is why they remain in Portuguese.

## Tests

Each service has unit tests of its **service layer with Mockito**, plus tests of the Kafka listeners/publishers, and web-layer tests that boot the real security configuration to prove the `401` / `403` / `409` contract. No Docker is needed to run them.

```bash
mvn -f logitrack/pom.xml test            # every service
mvn test                                 # one service, from inside its directory
```

| Service | Tests |
|---|---:|
| auth-service | 29 |
| user-service | 33 |
| order-service | 73 |
| delivery-service | 47 |
| tracking-service | 29 |

The full flow across services (Kafka, PostgreSQL, DynamoDB) is covered by [`scripts/smoke-test.sh`](scripts/smoke-test.sh), which runs against the Compose stack. A GitHub Actions workflow ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs the tests on every push.

## Running a service outside Docker

Start only the infrastructure, then run the service you are working on from your IDE or with Maven (Java 21):

```bash
docker compose up -d postgres kafka localstack     # plus user-service for the auth-service
cd logitrack/order-service
mvn spring-boot:run
```

The defaults of every `application.yml` point to `localhost` (PostgreSQL `5432`, Kafka `29092`, LocalStack `4566`), so no extra configuration is needed.

## Configuration

Compose reads optional overrides from environment variables or a `.env` file; copy [`.env.example`](.env.example) to start.

| Variable | Default | Description |
|---|---|---|
| `JWT_SECRET` | dev value | HS256 secret shared by all services (≥ 32 characters). |
| `INTERNAL_API_KEY` | dev value | Key protecting the user-service `/internal/**` endpoints. |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` / `POSTGRES_PORT` | `logitrack` / `logitrack` / `5432` | PostgreSQL credentials and host port. |
| `BOOTSTRAP_ADMIN_NAME` / `_EMAIL` / `_PASSWORD` | `LogiTrack Admin` / `admin@logitrack.com` / `Admin@123` | First administrator. |
| `COURIER_MAX_ACTIVE_DELIVERIES` | `3` | Open deliveries one courier may carry. |

Each service README lists its own variables.

## Troubleshooting

| Problem | Fix |
|---|---|
| `port is already allocated` | Another program uses the port. Stop it, or change the host side of the mapping in `docker-compose.yml` (for PostgreSQL set `POSTGRES_PORT=5433`). |
| Containers restart or get killed | Docker needs more memory: give it 4 GB or more (Docker Desktop → Settings → Resources). |
| `database "…db" does not exist` | The database init script only runs when the PostgreSQL volume is created. Run `docker compose down -v` and start again. |
| Login works but another service answers `401` | `JWT_SECRET` differs between services. Use the same value everywhere (Compose does this for you). |
| The tracking history is empty after restarting | LocalStack's community edition does not persist data; the history lives only as long as its container. |
| Services take a while to become healthy | Normal on the first start (Flyway migrations, Kafka topic creation). Watch with `docker compose logs -f <service>`. |

## Design decisions and known limitations

* **Credentials stay in one place.** The user-service owns passwords; the auth-service only asks it to verify them. The auth-service owns refresh tokens, which is why it has a database.
* **Shared HS256 secret.** Simple and enough for this exercise. In production prefer asymmetric signing (RS256) with a JWKS endpoint so only the auth-service holds the private key.
* **Events are published after commit but without a transactional outbox.** If Kafka is unreachable at that exact moment the event is lost (it is logged). An outbox table would make publishing atomic.
* **No dead-letter topic.** A record that keeps failing is retried and then logged and skipped.
* **No API gateway.** Every service is exposed on its own port to keep the exercise easy to inspect; a gateway would normally be the single entry point.
* **LocalStack data is ephemeral** (see above), and the default secrets/passwords are for local development only.
* **`CANCELADO`** is a fifth status added to the four in the specification, so that cancellation has a terminal state.

## Repository layout

```
.
├── docker-compose.yml          # the whole environment, one command
├── docker/postgres/            # creates one database per service
├── scripts/smoke-test.sh       # end-to-end check against the running stack
├── .github/workflows/ci.yml    # tests on every push
└── logitrack/
    ├── pom.xml                 # convenience aggregator (services remain independent)
    ├── auth-service/           # src/, Dockerfile, README.md, pom.xml
    ├── user-service/
    ├── order-service/
    ├── delivery-service/
    └── tracking-service/
```
