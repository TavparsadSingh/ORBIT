# ORBIT

ORBIT is a Kubernetes-focused Agentic DevOps research prototype: a controlled, evidence-grounded, human-approved workflow for diagnosing and recovering from selected Kubernetes failures.

- Specification: `docs/` (start with `docs/ARCHITECTURE.md`)
- Development instructions: `AGENTS.md`
- Current state: `STATUS.md`

## Prerequisites

- Java 21
- Maven
- Docker (local PostgreSQL 17 container)
- Git

## Local development procedure (PowerShell)

### 1. Start PostgreSQL

```powershell
docker start orbit-postgres
docker ps        # orbit-postgres should report healthy
```

Connection defaults: `localhost:5432`, database `orbit`, user `orbit`.
The database password is **not** stored anywhere in this repository — you supply it manually in the next step.

### 2. Set environment variables (per shell session)

```powershell
$env:DB_PASSWORD="<your local dev database password>"
$env:JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Kolkata"
```

`JAVA_TOOL_OPTIONS` is required in this environment — see the Environment variables table below for why.

Optional overrides (defaults shown):

| Variable | Default |
|---|---|
| `DB_HOST` | `localhost` |
| `DB_PORT` | `5432` |
| `DB_NAME` | `orbit` |
| `DB_USERNAME` | `orbit` |
| `SERVER_PORT` | `8080` |

### 3. Run the backend

```powershell
cd backend
mvn spring-boot:run
```

On first start, Flyway applies `backend/src/main/resources/db/migration/V1__initial_schema.sql`. Hibernate runs in validation mode only (`ddl-auto: validate`); the schema is owned by the migration.

### 4. Verify

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
# -> status: UP
```

### Tests

```powershell
cd backend
mvn test        # hermetic — no database required
```

## Environment variables

| Name | Required | Default | Purpose |
|---|---|---|---|
| `DB_PASSWORD` | Yes (startup fails closed without it) | none | PostgreSQL password; supplied manually per shell |
| `JAVA_TOOL_OPTIONS` | **Yes — required here** | none | `-Duser.timezone=Asia/Kolkata`. Required for this local setup: pgjdbc sends the JVM default timezone (`Asia/Calcutta` on this machine) and this `postgres:17` container only ships `Asia/Kolkata`, so without it the server rejects the connection with `invalid value for parameter "TimeZone"` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` | No | `localhost` / `5432` / `orbit` / `orbit` | Datasource location |
| `SERVER_PORT` | No | `8080` | Backend HTTP port |

## .env files (optional convenience only)

Spring Boot does **not** load `.env` files automatically, and this project does not depend on `.env` loading.

- `.env.example` — committed template with placeholder values (safe to share).
- `.env` — git-ignored local scratch file, optional. If you keep one, copy its values into `$env:` lines in your shell yourself.

Never commit real credentials.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `Unable to obtain connection from database: FATAL: password authentication failed for user "orbit"` | `DB_PASSWORD` not set (or wrong) in the shell that launches the backend | Set `$env:DB_PASSWORD="<...>"` in that same shell, then rerun `mvn spring-boot:run` |
| `invalid value for parameter "TimeZone": "Asia/Calcutta"` | JVM default timezone missing from container tzdata | `$env:JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Kolkata"` before starting |
| `Connection refused` / unable to obtain JDBC connection | Database container not running | `docker start orbit-postgres`, check `docker ps` for healthy |
| `Port 8080 was already in use` | Another process owns the port | Stop the conflicting process or `$env:SERVER_PORT=8081` |
| Flyway `Migration checksum mismatch` or validate failure | An already-applied migration file was edited | Never edit an applied migration; add a new `V2__*.sql` (see `docs/DATABASE_SCHEMA.md`) |
| `relation "..." does not exist` during startup | Schema not created yet | Start the backend once so Flyway applies `V1` |

## Repository layout

- `backend/` — Spring Boot control plane (REST API, policy, approval, audit, persistence)
- `docs/` — frozen specification set
- `AGENTS.md` — development instructions for agents and contributors
- `STATUS.md` — current operational state

## Security notes

- Never commit real credentials. `.env` is git-ignored; only `.env.example` (placeholders) is versioned.
- The database password exists only in your process environment and the database container's own configuration.
