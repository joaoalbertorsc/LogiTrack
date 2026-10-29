# user-service

Owns user accounts, passwords and roles.

| | |
|---|---|
| Port | `8082` |
| Swagger UI | http://localhost:8082/swagger-ui.html |
| Database | PostgreSQL `userdb` |
| Kafka | not used |
| Called by | `auth-service` (internal API) |

## Responsibility

* Registration of customers and administrator-driven creation of any account.
* Role management (`ADMIN`, `CLIENTE`, `ENTREGADOR`) and soft deactivation.
* Credential verification for the auth-service, through an **internal API** protected by an API key.

Passwords are stored as BCrypt hashes. E-mails are normalised to lower case and are unique.

## Roles

| Role | Meaning |
|---|---|
| `ADMIN` | Manages users, sees everything. |
| `CLIENTE` | Places and follows orders. The only role that can self-register. |
| `ENTREGADOR` | Courier: picks up and delivers orders. |

## Public API

| Method | Path | Who | Description |
|---|---|---|---|
| `POST` | `/api/users/register` | public | Self-registration, always creates a `CLIENTE`. |
| `POST` | `/api/users` | `ADMIN` | Creates a user with any role. |
| `GET` | `/api/users` | `ADMIN` | Paginated list (`page`, `size`, `sort`). |
| `GET` | `/api/users/me` | any authenticated | The caller's own account. |
| `GET` | `/api/users/{id}` | `ADMIN` or the user itself | One account (`403` for anyone else). |
| `PATCH` | `/api/users/{id}/role` | `ADMIN` | Changes the role. An admin cannot change their own role. |
| `DELETE` | `/api/users/{id}` | `ADMIN` | Deactivates the account (soft delete). An admin cannot deactivate themself. |

Responses use a common error body: `{timestamp, status, error, message, path, details[]}`. Missing/invalid tokens answer `401`, authenticated callers without the required role answer `403`.

## Internal API

Used by the auth-service only, hidden from Swagger, protected by the `X-Internal-Key` header (a wrong or missing key answers `403`, so a misconfigured key is not confused with bad credentials).

| Method | Path | Description |
|---|---|---|
| `POST` | `/internal/users/authenticate` | `{email, password}` → user, or `401`. Inactive users are rejected like wrong passwords. |
| `GET` | `/internal/users/{id}` | Active user by id, `404` when unknown or inactive. |

## Bootstrap administrator

On startup, if the database has no `ADMIN`, one is created from `BOOTSTRAP_ADMIN_*` (default `admin@logitrack.com` / `Admin@123`). **Change the password outside local development.** Leave `BOOTSTRAP_ADMIN_EMAIL` empty to disable the feature.

## Configuration

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8082` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/userdb` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `logitrack` / `logitrack` | database credentials |
| `JWT_SECRET` | dev value | HS256 secret shared by all services |
| `INTERNAL_API_KEY` | dev value | key accepted on `/internal/**` |
| `BOOTSTRAP_ADMIN_NAME` / `_EMAIL` / `_PASSWORD` | `LogiTrack Admin` / `admin@logitrack.com` / `Admin@123` | first administrator |

## Layout

```
src/main/java/com/logitrack/user
├── controller   UserController, InternalUserController
├── service      UserService
├── repository   UserRepository
├── entity       User, Role
├── dto          RegisterUserRequest, CreateUserRequest, UpdateRoleRequest, CredentialsRequest, UserResponse, ApiError
├── config       SecurityConfig (two filter chains), OpenApiConfig, WebConfig, AdminBootstrapRunner, properties
├── security     AuthenticatedUser, InternalApiKeyFilter, JSON 401/403 handlers
└── exception    GlobalExceptionHandler and domain exceptions
```

Schema migrations live in `src/main/resources/db/migration` (Flyway); Hibernate only validates the schema.

## Run and test

```bash
mvn test
docker build -t user-service .
```

`UserServiceTest` covers the service layer with Mockito; `UserControllerSecurityTest` boots the real security configuration to prove the `401` / `403` rules and the internal API key.
