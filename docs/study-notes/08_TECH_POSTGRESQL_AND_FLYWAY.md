# Book 8 — PostgreSQL and Flyway

> **Purpose.** Database fundamentals through to the exact schema in this repository, plus a precise
> account of which profile uses which schema-management strategy — including the places where the
> configuration, the migrations and the documentation disagree.

---

## 1. Why a relational database at all

The control plane stores **decisions**, not observations:

| Stored | Not stored |
|---|---|
| who the operator is | metric samples |
| which service exists | pod phases over time |
| which incident was opened | raw log lines |
| which evidence was cited (a snapshot) | cluster events |
| which action was proposed and why | Prometheus series |
| who approved it, when, with what comment | |
| what verification concluded | |

That distinction is the whole argument for PostgreSQL here. An approval is a fact with integrity
constraints (an action must exist, an incident must exist, one decision per action). Telemetry is a
time series better served by Prometheus and the Kubernetes API.

**Why not store telemetry in Postgres too?** Because then the database becomes a bottleneck and an
operational liability, and the "PostgreSQL is not a telemetry store" boundary (a frozen decision) would
be violated. Say it as a design decision, not an oversight.

---

## 2. Relational fundamentals you will be asked about

| Term | Meaning |
|---|---|
| **Relation / table** | A set of tuples with a fixed schema |
| **Primary key** | Unique, non-null row identity. ORBIT uses `UUID` |
| **Foreign key** | Referential integrity: the referenced row must exist |
| **Unique constraint** | No duplicate non-null values (`users.username`, `incidents.incident_number`) |
| **Index** | A B-tree (usually) that makes equality/range lookups sublinear |
| **Normalisation** | Removing redundancy by splitting facts into their own relations |
| **Transaction** | All-or-nothing group of statements (`BEGIN … COMMIT`/`ROLLBACK`) |
| **ACID** | Atomicity, Consistency, Isolation, Durability |
| **MVCC** | Multi-Version Concurrency Control: readers do not block writers |
| **Isolation level** | How much concurrency anomaly a transaction tolerates |

**PostgreSQL's default isolation is `READ COMMITTED`.** Each statement sees a snapshot as of the
statement's start. Two concurrent `UPDATE`s on the same row still serialise (the second re-reads), so
lost updates are prevented. `SERIALIZABLE` would additionally prevent write skew, at the cost of
retries.

**ORBIT does not set an isolation level and does not use explicit transactions.** Every repository
call is its own auto-commit transaction. See §7.4 for what that costs.

---

## 3. PostgreSQL specifics that matter here

### 3.1 Types used

| Type | Where | Note |
|---|---|---|
| `UUID` | every primary key and most FKs | 16 bytes, generated in Java (`UUID.randomUUID()`), not by the database |
| `VARCHAR` | names, statuses, codes | Unbounded by default in Postgres; there is no `VARCHAR(n)` in `V1` |
| `TEXT` | descriptions, and **every JSON payload column from `V3` onwards** | No length limit; TOAST-compressed when large |
| `JSONB` | `V1` only: `deployments.metadata`, `diagnoses.evidence_references`, `diagnoses.model_metadata`, `actions.parameters`, `actions.execution_result`, `audit_logs.event_data` | Binary, indexable, key-order-insensitive; `V3` converts all six to `TEXT` |
| `TIMESTAMP` | all timestamps | **Without** time zone; values are `LocalDateTime` from Java |
| `BOOLEAN` | flags | |
| `INTEGER` | revisions, replica counts | |
| `DECIMAL` | `diagnoses.confidence` | V1 is unbounded; the entity declares `precision=4, scale=2` |

**`TIMESTAMP` vs `TIMESTAMPTZ`:** ORBIT uses `LocalDateTime` and `TIMESTAMP`, so the value has no
zone. That is why `README.md` insists on `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata`: the JDBC
driver sends the JVM default zone name, and a container that only ships `Asia/Kolkata` rejects
`Asia/Calcutta`. With `TIMESTAMPTZ` this class of bug disappears — a good answer to "what would you
change in the schema?".

### 3.2 JSONB vs TEXT — the mismatch and its fix

`V1` declares the JSON payload columns as `JSONB` (matching `docs/DATABASE_SCHEMA.md`), while the JPA
entities declare the same fields as `columnDefinition = "TEXT"`. The application only ever stores a JSON
*string* (`objectMapper.writeValueAsString(parameters)`) and reads it back as a string, so both physical
types work at runtime — but they are not interchangeable under `ddl-auto: validate`.

`V3__align_json_columns_with_entities.sql` resolves the conflict in favour of the entities:

```sql
ALTER TABLE deployments ALTER COLUMN metadata           TYPE TEXT USING metadata::text;
ALTER TABLE diagnoses   ALTER COLUMN evidence_references TYPE TEXT USING evidence_references::text;
ALTER TABLE diagnoses   ALTER COLUMN model_metadata      TYPE TEXT USING model_metadata::text;
ALTER TABLE actions     ALTER COLUMN parameters          TYPE TEXT USING parameters::text;
ALTER TABLE actions     ALTER COLUMN execution_result    TYPE TEXT USING execution_result::text;
ALTER TABLE audit_logs  ALTER COLUMN event_data          TYPE TEXT USING event_data::text;
```

`USING <column>::text` serialises any existing `JSONB` value, so the migration preserves data. The
file's header states the trade-off honestly: no query in the repository uses `JSONB` operators, so
nothing is lost *today* — but GIN indexing and `->>` querying are given up. The alternative fix (map the
entities with `@JdbcTypeCode(SqlTypes.JSON)`) keeps `JSONB` and is the better long-term answer. Being
able to give both, and say why the simpler one was chosen for a prototype, is the viva-grade answer.

**Sequence to state:** `V1` creates `JSONB` → `V2` adds the missing columns → `V3` aligns the six JSON
columns with the `TEXT` mappings → `ddl-auto: validate` now passes on a Flyway-built schema.

### 3.3 Indexes in `V1`

```sql
CREATE INDEX ON services (project_id);
CREATE INDEX ON deployments (service_id);
CREATE INDEX ON incidents (project_id);
CREATE INDEX ON incidents (service_id);
CREATE INDEX ON incidents (status);
CREATE INDEX ON diagnoses (incident_id);
CREATE INDEX ON actions (incident_id);
CREATE INDEX ON actions (status);
CREATE INDEX ON approvals (action_id);
CREATE INDEX ON approvals (decision);
CREATE INDEX ON audit_logs (incident_id);
CREATE INDEX ON audit_logs (action_id);
CREATE INDEX ON audit_logs (created_at);
```

Every index mirrors a repository access path:

| Index | Query it serves |
|---|---|
| `incidents (project_id)` | `findByProjectIdOrderByCreatedAtDesc` |
| `incidents (status)` | dashboard counts |
| `actions (incident_id)` | aggregate assembly |
| `actions (status)` | pending work |
| `approvals (decision)` | `findByDecision("PENDING")` |
| `audit_logs (incident_id)` | `findByIncidentIdOrderByCreatedAtAsc` |

**Missing index worth naming:** `incidents.incident_number` has a UNIQUE constraint, which creates an
index implicitly — good, because `findByIncidentNumber` uses it. But
`incidents (project_id, created_at DESC)` would be a better composite for the ordered list than the
single-column index. That is a concrete, credible performance answer.

---

## 4. The schema, table by table

### 4.1 `V1__initial_schema.sql` (114 lines, 8 tables)

```sql
users(id UUID PK, username VARCHAR NOT NULL UNIQUE, password_hash VARCHAR NOT NULL,
      role VARCHAR NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL,
      active BOOLEAN NOT NULL)

projects(id UUID PK, name VARCHAR UNIQUE, description TEXT,
         created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)

services(id UUID PK, project_id UUID NOT NULL REFERENCES projects(id),
         name VARCHAR NOT NULL, namespace VARCHAR NOT NULL,
         workload_name VARCHAR NOT NULL, workload_kind VARCHAR NOT NULL,
         created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)

deployments(id UUID PK, service_id UUID NOT NULL REFERENCES services(id),
            revision INTEGER NOT NULL, image VARCHAR NOT NULL, status VARCHAR NOT NULL,
            deployed_at TIMESTAMP NOT NULL, metadata JSONB)

incidents(id UUID PK, project_id UUID NOT NULL REFERENCES projects(id),
          service_id UUID NOT NULL REFERENCES services(id), source VARCHAR NOT NULL,
          description TEXT, status VARCHAR NOT NULL, detected_at TIMESTAMP NOT NULL,
          resolved_at TIMESTAMP, created_by UUID REFERENCES users(id),
          created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)

diagnoses(id UUID PK, incident_id UUID NOT NULL REFERENCES incidents(id),
          category VARCHAR NOT NULL, summary TEXT NOT NULL, confidence DECIMAL,
          evidence_references JSONB NOT NULL, explanation TEXT, model_metadata JSONB,
          created_at TIMESTAMP NOT NULL)

actions(id UUID PK, incident_id UUID NOT NULL REFERENCES incidents(id),
        diagnosis_id UUID NOT NULL REFERENCES diagnoses(id), action_type VARCHAR NOT NULL,
        target_service_id UUID NOT NULL REFERENCES services(id), parameters JSONB NOT NULL,
        reason TEXT NOT NULL, risk_level VARCHAR NOT NULL, approval_required BOOLEAN NOT NULL,
        status VARCHAR NOT NULL, execution_result JSONB,
        created_at TIMESTAMP NOT NULL, executed_at TIMESTAMP)

approvals(id UUID PK, action_id UUID NOT NULL REFERENCES actions(id),
          requested_at TIMESTAMP NOT NULL, decided_at TIMESTAMP,
          decided_by UUID REFERENCES users(id), decision VARCHAR NOT NULL, comment TEXT)

audit_logs(id UUID PK, incident_id UUID REFERENCES incidents(id),
           action_id UUID REFERENCES actions(id), user_id UUID REFERENCES users(id),
           event_type VARCHAR NOT NULL, event_data JSONB, created_at TIMESTAMP NOT NULL)
```

> **Read this excerpt as `V1` history, not as the final physical schema.** The six `JSONB` columns above
> are converted to `TEXT` by `V3` (§4.5). Everything else in the excerpt is still what the database has.

### 4.2 `V2__reconcile_entities.sql` (31 lines)

```sql
ALTER TABLE users       ADD COLUMN must_change_credentials BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE services    ADD COLUMN status VARCHAR NOT NULL DEFAULT 'HEALTHY';

ALTER TABLE deployments ADD COLUMN previous_revision INTEGER;
ALTER TABLE deployments ADD COLUMN replicas INTEGER NOT NULL DEFAULT 1;
ALTER TABLE deployments ADD COLUMN available_replicas INTEGER NOT NULL DEFAULT 1;

ALTER TABLE incidents   ADD COLUMN incident_number VARCHAR NOT NULL UNIQUE;
ALTER TABLE incidents   ADD COLUMN failure_type VARCHAR;
ALTER TABLE incidents   ADD COLUMN outcome VARCHAR;

ALTER TABLE actions     ADD COLUMN policy_status VARCHAR NOT NULL DEFAULT 'PASSED';
ALTER TABLE actions     ADD COLUMN policy_reason TEXT;
ALTER TABLE actions     ADD COLUMN expected_verification TEXT;

ALTER TABLE approvals   ADD COLUMN incident_id UUID NOT NULL REFERENCES incidents(id);

ALTER TABLE audit_logs  ADD COLUMN label VARCHAR NOT NULL;
ALTER TABLE audit_logs  ADD COLUMN detail TEXT;
```

### 4.3 What V2 teaches (and what it admits)

V2 exists because the entities were written first and drifted from V1. The header says so:

> *"Add missing columns/tables to match JPA entities… ensure the relational schema exactly reflects the
> domain model before switching to `ddl-auto=validate`."*

| Gap | Lesson |
|---|---|
| `users.must_change_credentials` missing | The rotation feature was added after the schema |
| `services.status` missing | Live health was added later |
| `incidents.incident_number` missing | Display IDs (`INC-001`) were added for the UI |
| `actions.policy_*` missing | Policy state needed its own columns, not JSON |
| `approvals.incident_id` missing | Denormalised for query convenience |
| `audit_logs.label` / `detail` missing | The timeline needed human-readable text |

**Three defects in V2 that you should be able to name:**

1. `ADD COLUMN incident_number VARCHAR NOT NULL UNIQUE` **without a default** fails on any table with
   rows. It only works on an empty database.
2. `ADD COLUMN label VARCHAR NOT NULL` (audit_logs) has the same problem.
3. `ADD COLUMN approvals.incident_id UUID NOT NULL REFERENCES incidents(id)` also requires the table to
   be empty.

So V2 is a *greenfield* reconciliation script. On an existing deployment you would need three steps per
column: add nullable → backfill → set `NOT NULL`.

### 4.4 Entity ↔ DDL alignment

| Field | `V1` DDL | Entity | After `V3` |
|---|---|---|---|
| `diagnoses.evidence_references` | `JSONB NOT NULL` | `TEXT` | `TEXT` ✅ |
| `diagnoses.model_metadata` | `JSONB` | `TEXT` | `TEXT` ✅ |
| `actions.parameters` | `JSONB NOT NULL` | `TEXT` | `TEXT` ✅ |
| `actions.execution_result` | `JSONB` | `TEXT` | `TEXT` ✅ |
| `audit_logs.event_data` | `JSONB` | `TEXT` | `TEXT` ✅ |
| `deployments.metadata` | `JSONB` | `TEXT` | `TEXT` ✅ |
| `actions.diagnosis_id` | `NOT NULL REFERENCES diagnoses` | `nullable` (no constraint declared) | still looser than the DDL |
| `diagnoses.confidence` | `DECIMAL` | `precision=4, scale=2` | `DECIMAL` accepts the narrower mapping |

So six of the eight mismatches are closed by `V3`; `actions.diagnosis_id` and the `confidence`
precision remain tolerable differences (`validate` does not reject a column that is *more* permissive
than the mapping). Volunteer this if the schema comes up — it shows you read the entities, the
migrations, and the Hibernate mode together.

### 4.5 `V3__align_json_columns_with_entities.sql` (23 lines)

The migration exists because `validate` is a *strict* comparison: Hibernate rejects `JSONB` when the
mapping says `TEXT` (`found [jsonb (Types#OTHER)], but expecting [text (Types#VARCHAR)]`). It is six
`ALTER TABLE <table> ALTER COLUMN <column> TYPE TEXT USING <column>::text` statements — one per JSON column — plus a header that
records the reasoning. It is the corrective for the `V1`/entity drift, and the honest lesson is that
`V1` should have matched the entities (or the entities should have used a JSON type mapping) from the
start.

**Order matters in the answer:** `V1` (tables) → `V2` (missing columns) → `V3` (types). Three
migrations, three different classes of drift: absent tables, absent columns, wrong types.

---

## 5. ERD

```
              users
                │ created_by
                │ decided_by
                ▼
projects ──< services ──< deployments
    │            │
    │            │ target_service_id
    ▼            ▼
incidents ──< diagnoses
    │  │           │
    │  │           ▼
    │  └──────< actions ──< approvals
    │              │
    └──────────────┴──< audit_logs
```

| Relationship | Cardinality | Enforced by |
|---|---|---|
| project → services | 1:N | `services.project_id NOT NULL REFERENCES projects(id)` |
| service → deployments | 1:N | `deployments.service_id` |
| project → incidents | 1:N | `incidents.project_id` |
| service → incidents | 1:N | `incidents.service_id` |
| incident → diagnoses | 1:N (1 in practice) | `diagnoses.incident_id` |
| incident → actions | 1:N (1 in practice) | `actions.incident_id` |
| action → approvals | 1:N (1 in practice) | `approvals.action_id` |
| incident/action → audit_logs | 1:N | nullable FKs |

**Why the entities carry UUIDs instead of `@ManyToOne`:** explicit IDs avoid lazy-loading surprises
and bidirectional graph construction. The cost is manual joins in `IncidentController`, which fetches
the diagnosis, action, approval, verification and audit rows one by one.

---

## 6. Flyway

### 6.1 How it works

```
app start
  └── Flyway scans classpath:db/migration
        ├── V1__initial_schema.sql   → not applied? run it
        ├── V2__reconcile_entities.sql → not applied? run it
        └── record (installed_rank, version, description, checksum, success) in flyway_schema_history
```

| Rule | Consequence |
|---|---|
| Filename `V<version>__<description>.sql` | The version orders execution; `V10` runs after `V9`, not after `V1` lexically |
| Applied files are immutable | Editing one changes the checksum ⇒ startup fails with "Migration checksum mismatch" |
| `flyway_schema_history` is the ledger | Never delete it manually; it is the only record of what ran |
| `baseline-on-migrate: true` | An existing non-empty database is baselined instead of blowing up |
| `baseline-validation: true` | The baseline marker is validated too |
| Repeatable migrations (`R__name.sql`) | Re-run whenever the checksum changes (none used here) |

### 6.2 The ORBIT configuration, exactly

`application.yml` (**default profile**):

```yaml
spring:
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:h2:file:./data/orbitdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE}
    username: ${DB_USERNAME:sa}
    password: ${DB_PASSWORD:}
  jpa:
    hibernate:
      ddl-auto: update
  flyway:
    enabled: false
```

`application-postgres.yml` (**`postgres` profile**):

```yaml
spring:
  flyway:
    enabled: true
    baseline-on-migrate: true
    baseline-validation: true
  datasource:
    url: jdbc:postgresql://localhost:5432/orbit
    username: orbit_user
    password: ${DB_PASSWORD:}
    hikari: { maximum-pool-size: 10, connection-timeout: 30000, idle-timeout: 600000, max-lifetime: 1800000 }
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate: { format_sql: true, use_sql_comments: true, default_schema: public }
  http:
    session:
      cookie: { http-only: true, secure: false, same-site: strict }
orbit:
  jwt:
    secret: orbit-agentic-devops-jwt-secret-key-32-chars-min-secure-2026
    expiration-ms: 86400000
    algorithm: HS256
server:
  port: 8080
  # no servlet.context-path: controllers already map /api/v1/**
management:
  endpoints:
    web:
      exposure: { include: health,info,beans }
```

### 6.3 The three discrepancies you must state correctly

**(a) The default path does not use Flyway.** `flyway.enabled: false` + `ddl-auto: update` means
Hibernate creates/alters the schema. `V1`, `V2` and `V3` are therefore **unused** in the default local
demo. Flyway runs only under the `postgres` profile.

**(b) `README.md` describes the PostgreSQL path as the normal one** ("On first start, Flyway applies
`V1__initial_schema.sql`… Hibernate runs in validation mode only"). That is true only with the
`postgres` profile active. Credentials are now consistent across the three files — database `orbit`,
user `orbit_user`, password from `DB_PASSWORD` — but that took a deliberate fix: Compose originally
created `orbit_db`/`orbit_admin`, which is why the historical error is still worth knowing. If you ever
bump the volume, `docker compose down -v` is required because the official image only honours
`POSTGRES_*` on first initialisation.

**(c) Compose does not activate the profile.** `docker-compose.yml` sets
`SPRING_PROFILES_ACTIVE` only as a **comment** (`# SPRING_PROFILES_ACTIVE: k8s`). So the Compose stack
runs PostgreSQL through the **default** profile, with env overrides for URL/user/password and
`SPRING_JPA_HIBERNATE_DDL_AUTO=update`. Result: the Compose database is created by Hibernate, not by
Flyway.

**The `context-path` trap — worth knowing even though it is fixed.** `application-postgres.yml` used to
set `server.servlet.context-path: /api/v1` while every controller is already mapped under `/api/v1`,
producing `/api/v1/api/v1/incidents`. The file now carries a comment where the property was, explaining
why it must not come back. If an examiner asks "what would break the profile?", this is the answer, and
it is a better answer *because* you can explain the failure rather than recite a fix: the path is
consumed by Spring before `AuthInterceptor` sees the request URI, so its public-path checks
(`/api/v1/auth/login`, `/api/v1/health`, `/error`) would stop matching and every request would be
rejected as unauthenticated.

---

## 7. H2 vs PostgreSQL

| Aspect | H2 (default) | PostgreSQL 17 |
|---|---|---|
| Storage | file `./data/orbitdb` with `AUTO_SERVER=TRUE` | server, WAL |
| Compatibility | `MODE=PostgreSQL; DATABASE_TO_LOWER=TRUE` | native |
| JSON | limited (`JSON` type, few operators) | `JSONB` with operators and GIN — *not used*: `V3` stores JSON as `TEXT` |
| Schema owner | Hibernate (`ddl-auto: update`) | Flyway (`V1`→`V3`) when the profile is active |
| Extra dependency | none | container |
| Concurrency | single-writer-ish | MVCC, many writers |
| Use in ORBIT | zero-setup demo, `start-orbit.ps1` | "production-shaped" path, Compose |
| Test profile | in-memory `create-drop` | not used |

**Why keep H2 at all?** Because the primary artefact is a demo that must start on a marker's laptop
with Java, Node, and Python. A database server is a fourth prerequisite that adds a failure mode to the
demo for no pedagogical gain.

**The honest trade-off:** H2's PostgreSQL mode is close enough for JPA, not close enough for
`JSONB`-specific SQL or constraint semantics. Nothing in the repository uses those, so the gap never
bites — but it is a gap.

### 7.1 Transactions in practice

```
POST /approvals/{id}/approve
   approvalRepository.save(app)      ← tx 1 (committed)
   actionRepository.save(action)     ← tx 2
   incidentRepository.save(inc)      ← tx 3
   auditLogRepository.save(audit)    ← tx 4
```

If the process dies between 2 and 3, the approval says `APPROVED` while the action still says
`PENDING_APPROVAL`. The next `/execute` would then be refused (correctly), and the operator would see
an inconsistent aggregate.

**Fix:** `@Transactional` on the service method (or controller method) plus a unique constraint on
`approvals.action_id` to make the operation idempotent. Being able to say this is worth more than a
clean-looking answer that ignores it.

---

## 8. Queries you should be able to write

```sql
-- All incidents for a project, newest first (the dashboard query)
SELECT * FROM incidents WHERE project_id = $1 ORDER BY created_at DESC;

-- Full aggregate for one incident
SELECT i.incident_number, i.status, i.failure_type,
       d.category, d.confidence,
       a.action_type, a.policy_status, a.status AS action_status,
       ap.decision, ap.comment
FROM incidents i
LEFT JOIN diagnoses d ON d.incident_id = i.id
LEFT JOIN actions   a ON a.incident_id = i.id
LEFT JOIN approvals ap ON ap.action_id = a.id
WHERE i.id = $1;

-- Pending approvals (the inbox)
SELECT ap.* FROM approvals ap WHERE ap.decision = 'PENDING' ORDER BY ap.requested_at;

-- Who approved what, and when
SELECT u.username, ap.decision, ap.decided_at, ap.comment
FROM approvals ap JOIN users u ON u.id = ap.decided_by
ORDER BY ap.decided_at DESC;

-- Audit timeline
SELECT created_at, event_type, label, detail
FROM audit_logs WHERE incident_id = $1 ORDER BY created_at ASC;

-- How many actions were blocked by policy
SELECT policy_status, count(*) FROM actions GROUP BY policy_status;

-- Duplicate-approval check (what a unique index would enforce)
SELECT action_id, count(*) FROM approvals GROUP BY action_id HAVING count(*) > 1;
```

---

## 9. Operations

```powershell
# Connect
docker compose exec postgres psql -U orbit_user -d orbit

# Inspect
\dt                      -- tables
\d+ incidents            -- columns, indexes, constraints
\di                      -- indexes
SELECT * FROM flyway_schema_history ORDER BY installed_rank;
\d+ actions              -- confirm the JSON columns are TEXT after V3

# Destroy and recreate (development only)
docker compose down -v
docker compose up -d postgres

# Backup / restore
docker compose exec postgres pg_dump -U orbit_user orbit > orbit_backup.sql
docker compose exec -T postgres psql -U orbit_user orbit < orbit_backup.sql

# H2 console equivalent (default profile)
#   JDBC URL: jdbc:h2:file:./data/orbitdb
#   User: sa   Password: (empty)
```

**A caution that has cost people a day:** `docker compose down -v` deletes the named volume. There is
no backup unless you took one.

---

## 10. Failure catalogue

| Symptom | Cause | Diagnosis | Fix |
|---|---|---|---|
| `password authentication failed` | wrong/absent `DB_PASSWORD`, or volume initialised with different creds | `\du` in psql | set the right password; or `down -v` to re-init |
| `database "orbit" does not exist` | volume created by an older Compose file (e.g. `orbit_db`) | `\l` | recreate the volume: `docker compose down -v` |
| `FATAL: role "orbit_user" does not exist` | volume initialised with the old `orbit_admin` user | `\du` | recreate the volume |
| `invalid value for parameter "TimeZone": "Asia/Calcutta"` | JVM zone missing from the container | startup log | `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` |
| `relation "incidents" does not exist` | schema never created | `\dt` shows nothing | run once with `ddl-auto: update`, or enable Flyway on an empty DB |
| `found [jsonb (Types#OTHER)], but expecting [text (Types#VARCHAR)]` | `V1` ran, `V3` did not, and `validate` is on | `\d+ actions` shows `jsonb` | apply `V3`, or re-run Flyway with `validate` off |
| `Migration checksum mismatch` | an applied migration was edited | `flyway_schema_history` | never edit applied files; add `V4__<description>.sql` |
| `Detected failed migration` | a migration errored mid-way | history row with `success = false` | fix forward; `flyway repair` only after understanding the state |
| `column "incident_number" contains null values` | V2 applied to a non-empty table | — | three-step migration (nullable → backfill → not null) |
| `duplicate key value violates unique constraint` | re-seeding or re-applying | constraint name | make the operation idempotent |
| `too many connections` | pool/limit mismatch | `SELECT count(*) FROM pg_stat_activity` | align `maximum-pool-size` with `max_connections` |
| `could not serialize access` | `SERIALIZABLE` + contention | — | retry, or use a lower isolation level |
| H2 `Database may be already in use` | two processes on one file without `AUTO_SERVER` | — | keep `AUTO_SERVER=TRUE`, or stop the other process |
| Compose backend uses the wrong schema strategy | profile not active | `docker compose exec backend env \| Select-String PROFILE` | set `SPRING_PROFILES_ACTIVE` deliberately |

---

## 11. Twelve questions with answers

1. **Why PostgreSQL and not MongoDB?** Approval → action → incident is a chain of integrity
   constraints, not documents.
2. **Why is telemetry not stored here?** Scale, retention, and the frozen "Postgres is not a telemetry
   store" decision. Prometheus and the K8s API own it.
3. **Why UUID primary keys?** IDs are generated in the application before insert, so the aggregate can
   be built and referenced without a round trip; and they are unguessable.
4. **Why V1, V2 *and* V3?** Three classes of drift, in order: V1 was written before the entities, V2
   reconciles missing columns, V3 reconciles column *types* (`JSONB` → `TEXT`). The sequence is honest
   evidence of iterative development — and of `validate` doing its job.
5. **What does Flyway record?** `flyway_schema_history`: version, description, checksum, success, and
   execution order.
6. **Why does editing an applied migration break startup?** The checksum is compared; a mismatch means
   the applied schema may not match the file.
7. **Which profile actually uses Flyway?** `postgres`. The default profile uses Hibernate `update`
   with Flyway disabled.
8. **What was wrong with `application-postgres.yml`, and what is left?** It used to set
   `context-path: /api/v1`, double-prefixing every mapping; that is gone, and the file explains why.
   What remains is a committed JWT secret instead of an injected one — `DB_PASSWORD` is injected, the
   secret is not.
9. **Why `TIMESTAMP` and not `TIMESTAMPTZ`?** Legacy `LocalDateTime` mapping; it is also why the
   timezone env var is required. `TIMESTAMPTZ` is the better choice.
10. **Are the writes transactional?** No `@Transactional` exists; each repository call commits
    independently. That is a real limitation.
11. **Why indexes on `status` and `decision`?** They back the dashboard's "pending" and "active"
    queries, which run on every poll.
12. **How would you make V2 safe for production?** Add nullable, backfill, then add the `NOT NULL`
    constraint in a later migration.
