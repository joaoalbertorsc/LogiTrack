# auth-service

Authenticates users and issues the JWTs that every other LogiTrack service validates.

| | |
|---|---|
| Port | `8081` |
| Swagger UI | http://localhost:8081/swagger-ui.html |
| Database | PostgreSQL `authdb` (refresh tokens only) |
| Talks to | `user-service` (internal API, REST) |
| Kafka | not used |

## Responsibility

The auth-service **does not own user data**. It checks the credentials against the `user-service` internal API and, when they are valid, signs an access token. What it does own is the lifecycle of **refresh tokens**, which is the reason it has its own database.

```
client ── POST /api/auth/login ──► auth-service ── POST /internal/users/authenticate ──► user-service
                                        │                                                     │
                                        │◄───────────── id, name, email, role ────────────────┘
                                        ▼
                         signs HS256 JWT + stores a refresh token hash
```

## Endpoints

All endpoints are public.

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/auth/login` | Exchanges `{email, password}` for an access token and a refresh token. `401` for invalid credentials or inactive accounts, `503` when the user-service is unreachable. |
| `POST` | `/api/auth/refresh` | Exchanges a refresh token for a **new pair**. The presented token is revoked (rotation). The role is read again from the user-service, so role changes and deactivations apply at the next refresh. |
| `POST` | `/api/auth/logout` | Revokes a refresh token. Idempotent. |
| `GET` | `/actuator/health` | Health check. |

Response of `login` / `refresh`:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "q3dF...opaque...",
  "tokenType": "Bearer",
  "expiresIn": 1800
}
```

## Access token

HS256-signed JWT, 30 minutes by default.

| Claim | Meaning |
|---|---|
| `sub` | user id (UUID) |
| `iss` | `logitrack-auth` |
| `name`, `email` | user data, convenient for the other services |
| `roles` | `["ADMIN"]`, `["CLIENTE"]` or `["ENTREGADOR"]` |
| `iat`, `exp`, `jti` | issued-at, expiry, unique id |

The other services validate the signature, expiry and issuer with the shared `JWT_SECRET` and turn `roles` into Spring Security authorities (`ROLE_ADMIN`, ...).

## Refresh tokens

* Opaque, 256 bits of `SecureRandom`; only the **SHA-256 hash** is stored (`refresh_tokens` table).
* Single use: every refresh revokes the old token and issues a new one.
* **Reuse detection**: presenting an already revoked token revokes *all* the sessions of that user.

## Configuration

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8081` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/authdb` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `logitrack` / `logitrack` | database credentials |
| `JWT_SECRET` | dev value | HS256 secret, at least 32 characters, **shared by all services** |
| `JWT_ACCESS_TOKEN_TTL` | `30m` | access token lifetime |
| `JWT_REFRESH_TOKEN_TTL` | `7d` | refresh token lifetime |
| `USER_SERVICE_URL` | `http://localhost:8082` | base URL of the user-service |
| `INTERNAL_API_KEY` | dev value | sent as `X-Internal-Key` to the user-service |

## Layout

```
src/main/java/com/logitrack/auth
├── controller   AuthController
├── service      AuthService, JwtService, RefreshTokenService
├── client       UserServiceClient (RestClient adapter for the user-service)
├── repository   RefreshTokenRepository
├── entity       RefreshToken
├── dto          LoginRequest, RefreshTokenRequest, TokenResponse, UserInfo, ApiError
├── config       JwtProperties, UserServiceProperties, OpenApiConfig, AppConfig
└── exception    GlobalExceptionHandler and domain exceptions
```

## Run and test

```bash
mvn test                      # unit tests (Mockito) + web layer tests
docker build -t auth-service .
```

To run it locally you need PostgreSQL with an `authdb` database and a reachable user-service; the quickest way is `docker compose up -d postgres user-service` from the repository root, then `mvn spring-boot:run`.

Tests: `AuthServiceTest`, `JwtServiceTest`, `RefreshTokenServiceTest` (service layer, Mockito), `UserServiceClientTest` (HTTP adapter against a mock server) and `AuthControllerTest` (HTTP contract).
