# Book 3 — Docker and Docker Compose

> **Purpose.** Standalone handbook: from "what is an image" to "why is `host.docker.internal`
> needed here". Every concept is anchored to a file in this repository so the theory has a place to
> land.

---

## 1. The mental model

```
Dockerfile  ──build──►  Image  ──run──►  Container  ──join──►  Network
 (recipe)              (frozen FS)       (live process)          (DNS by name)
                            │
                            └──► Volume (persistent bytes outside the container FS)
```

| Term | Definition | ORBIT example |
|---|---|---|
| **Image** | An immutable, layered filesystem plus metadata (entrypoint, env, exposed ports) | `orbit/orders-service:v1.0.0` |
| **Container** | A running (or stopped) instance of an image, with its own writable layer and namespace | `orbit-backend` |
| **Layer** | One filesystem diff per Dockerfile instruction; cached and shared | `RUN mvn dependency:go-offline -B` is its own layer |
| **Registry** | Where images are stored/tagged | Not used — Kind side-loads local images |
| **Volume** | Docker-managed storage that survives container replacement | `orbit-postgres-data` |
| **Bind mount** | A host directory mapped into the container | `./infrastructure/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro` |
| **Network** | A virtual bridge with embedded DNS | `orbit-network` |
| **Build arg** | A value available **only during build** | `ARG VITE_USE_MOCK=false` |
| **Env var** | A value available **at runtime** | `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/orbit` |

**The distinction that gets tested:** `ARG` is build-time and inlined; `ENV` is runtime. Vite needs
`ARG` *and* `ENV` in the frontend Dockerfile because `vite build` reads `process.env` during the
build. Changing `VITE_USE_MOCK` after `docker build` has no effect.

---

## 2. Multi-stage builds — the pattern used everywhere here

```dockerfile
FROM <heavy-sdk> AS builder
  copy manifest, install deps, copy source, compile
FROM <small-runtime> AS runner
  COPY --from=builder <artefact> <destination>
```

**Why:** the compiler, package manager caches, and source never reach the shipped image. Smaller
image ⇒ smaller attack surface ⇒ faster pull/load.

| Dockerfile | Builder | Runner | What crosses the stage boundary |
|---|---|---|---|
| `backend/Dockerfile` | `maven:3.9.9-eclipse-temurin-21-alpine` | `eclipse-temurin:21-jre-alpine` | `/build/target/*.jar` → `app.jar` |
| `ai-service/Dockerfile` | `python:3.12-slim` | `python:3.12-slim` (clean) | `/install` → `/usr/local` (site-packages only) |
| `frontend/Dockerfile` | `node:22-alpine` | `nginx:1.27-alpine` | `/app/dist` → `/usr/share/nginx/html` |
| `services/*/Dockerfile` | `python:3.12-slim` | `python:3.12-slim` (clean) | `/install` → `/usr/local` |

Note the Python pattern uses the *same base twice* on purpose: `--prefix=/install` plus a clean
runtime stage drops `pip`'s build artefacts and any compiler toolchain while keeping the base
identical (no glibc/musl mismatch risk).

---

## 3. Every Dockerfile in ORBIT, line by line

### 3.1 `backend/Dockerfile`

```dockerfile
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build
COPY pom.xml .
RUN mvn dependency:go-offline -B          # ← layer cached on pom.xml alone
COPY src ./src
RUN mvn clean package -DskipTests -B      # ← invalidated only when src changes

FROM eclipse-temurin:21-jre-alpine AS runner
WORKDIR /app
RUN addgroup -S orbit && adduser -S orbituser -G orbit
COPY --from=builder /build/target/*.jar app.jar
ARG KUBECTL_VERSION=v1.31.4
ARG TARGETARCH
RUN apk add --no-cache curl ca-certificates && \
    curl -fsSLo /usr/local/bin/kubectl \
      "https://dl.k8s.io/release/${KUBECTL_VERSION}/bin/linux/${TARGETARCH:-amd64}/kubectl" && \
    chmod +x /usr/local/bin/kubectl && kubectl version --client && \
    apk del curl && mkdir -p /home/orbituser/.kube && chown -R orbituser:orbit /home/orbituser/.kube
USER orbituser
EXPOSE 8080
ENV KUBECONFIG=/home/orbituser/.kube/config \
    JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"
HEALTHCHECK --interval=20s --timeout=3s --start-period=30s --retries=3 \
  CMD wget -qO- http://localhost:8080/api/v1/health | grep -q "UP" || exit 1
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
```

Points to be able to explain:

1. **`COPY pom.xml` before `COPY src`** — the dependency layer survives source edits. This is the
   single most important Dockerfile optimisation and it is visible here.
2. **`-DskipTests`** — tests run in CI (`.github/workflows/ci.yml`), not in the image build. Building
   an image should not need a test database.
3. **`adduser` + `USER orbituser`** — the JVM does not run as root.
4. **kubectl is installed in the runtime stage**, because the `k8s` profile shells out to it.
   `apk del curl` removes the download tool afterwards; `wget` in the healthcheck comes from busybox.
5. **`TARGETARCH`** — BuildKit supplies it, so the same Dockerfile produces amd64 or arm64 images.
6. **`JAVA_OPTS` with `-Xmx512m`** — a predictable heap for a demo box; the JVM is told, not guessing.
7. **`sh -c "java $JAVA_OPTS -jar app.jar"`** — the only place a shell is used, and it exists purely
   to expand `JAVA_OPTS`. No user input reaches it.

### 3.2 `ai-service/Dockerfile`

```dockerfile
FROM python:3.12-slim AS builder
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir --prefix=/install -r requirements.txt

FROM python:3.12-slim AS runner
WORKDIR /app
RUN useradd -u 10001 -r -s /bin/false appuser
COPY --from=builder /install /usr/local
COPY app ./app
USER appuser
EXPOSE 8000
ENV PYTHONUNBUFFERED=1 \
    OLLAMA_BASE_URL="http://host.docker.internal:11434" \
    OLLAMA_MODEL="qwen2.5-coder:7b" \
    OLLAMA_TIMEOUT_SECONDS=25.0
HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/ai/v1/health')" || exit 1
ENTRYPOINT ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
```

1. **`--prefix=/install`** — installs into a staging prefix that can be copied wholesale.
2. **`useradd -u 10001 -r -s /bin/false`** — fixed UID, no login shell.
3. **`PYTHONUNBUFFERED=1`** — logs appear immediately in `docker logs`; without it a crash looks like
   silence.
4. **Healthcheck without curl** — `urllib` from the standard library, so the slim image needs no
   extra package.
5. **`OLLAMA_BASE_URL` default is `host.docker.internal`** — the container's `localhost` is *itself*,
   not the host. This default is why the AI container can reach Ollama on the host with no
   `network_mode: host`.

### 3.3 `frontend/Dockerfile`

```dockerfile
FROM node:22-alpine AS builder
WORKDIR /app
COPY package*.json ./
RUN npm ci                       # lockfile-exact install
COPY . .
ARG VITE_API_BASE_URL=/api/v1
ARG VITE_USE_MOCK=false
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_USE_MOCK=$VITE_USE_MOCK
RUN npm run build                # tsc -b && vite build

FROM nginx:1.27-alpine AS runner
RUN rm /etc/nginx/conf.d/default.conf && \
    printf '<server block: listen 80; listen 5173; root /usr/share/nginx/html; try_files $uri $uri/ /index.html; locations /api/ and /ai/>' > /etc/nginx/conf.d/orbit.conf
COPY --from=builder /app/dist /usr/share/nginx/html
EXPOSE 80 5173
HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 CMD wget -qO- http://localhost:80/ || exit 1
CMD ["nginx", "-g", "daemon off;"]
```

The generated Nginx config does four things:

| Directive | Purpose |
|---|---|
| `listen 80; listen 5173;` | Serves on the port Compose publishes for both 80 and 5173 |
| `root /usr/share/nginx/html; try_files $uri $uri/ /index.html;` | **SPA fallback** — a reload on `/incidents/INC-001` must not 404 |
| `location /api/ { proxy_pass http://backend:8080/api/; }` | Same-origin API calls: no CORS preflight, and the JWT cookie stays first-party |
| `location /ai/ { proxy_pass http://ai-service:8000/ai/; }` | Optional direct access to the AI service for debugging |

**Why proxy at all?** With `VITE_API_BASE_URL=/api/v1`, the browser talks only to the origin it was
served from. That removes CORS from the production path and makes `SameSite=Lax` cookies work
without `Secure`/cross-site caveats.

**`npm ci` vs `npm install`:** `ci` is deterministic and fails if `package-lock.json` disagrees with
`package.json`. In a container build that is exactly the check you want.

### 3.4 `services/*/Dockerfile` (four near-identical files)

```dockerfile
FROM python:3.12-slim AS builder
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir --prefix=/install -r requirements.txt
FROM python:3.12-slim AS runner
WORKDIR /app
RUN useradd -u 10001 -r -s /bin/false appuser
COPY --from=builder /install /usr/local
COPY app.py .
USER appuser
EXPOSE 8000
ENV PYTHONUNBUFFERED=1 SERVICE_VERSION=v1.0.0
HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/health')" || exit 1
ENTRYPOINT ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000"]
```

Four separate images (`orbit/orders-service`, `orbit/payments-service`, `orbit/inventory-service`,
`orbit/weather-service`) rather than one image with a parameter, because Kubernetes must be able to
restart/rollback them independently. Rollback needs independent revisions per workload.

---

## 4. `docker-compose.yml` in full

### 4.1 Service graph

```
                 ┌────────────┐
                 │  postgres  │  postgres:17-alpine   :5432
                 │  healthcheck: pg_isready
                 └──────┬─────┘
                        │ depends_on: condition: service_healthy
                 ┌──────▼─────┐          ┌────────────┐
                 │  backend   │◄─────────┤ ai-service │  :8000
                 │  :8080     │  HTTP    │            │
                 └──────┬─────┘          └──────┬─────┘
                        │                       │ host.docker.internal:11434
                 ┌──────▼─────┐                 ▼
                 │  frontend  │             Ollama (host)
                 │  :80 :5173 │
                 └────────────┘
                 ┌────────────┐   ┌────────────┐
                 │ prometheus │──►│  grafana   │
                 │  :9090     │    │  :3000     │
                 └──────┬─────┘    └────────────┘
                        │ host.docker.internal:8000-8003
                        ▼
                 demo services (host)
```

### 4.2 Key-by-key

| Service | Image / build | Ports | Depends on | Volumes |
|---|---|---|---|---|
| `postgres` | `postgres:17-alpine` | `5432:5432` | — | `orbit-postgres-data:/var/lib/postgresql/data` |
| `backend` | build `./backend` | `8080:8080` | `postgres` (healthy) | `${KUBECONFIG:-~/.kube/config}:/home/orbituser/.kube/config:ro` |
| `ai-service` | build `./ai-service` | `8000:8000` | — | — (uses `extra_hosts`) |
| `frontend` | build `./frontend` with `VITE_*` args | `5173:5173`, `80:80` | `backend`, `ai-service` | — |
| `prometheus` | `prom/prometheus:v2.54.1` | `9090:9090` | — | `prometheus.yml` (ro) |
| `grafana` | `grafana/grafana:11.2.0` | `3000:3000` | `prometheus` | `orbit-grafana-data` + 3 provisioning files (ro) |

Environment highlights:

```yaml
postgres:   POSTGRES_DB=orbit  POSTGRES_USER=orbit_user  POSTGRES_PASSWORD=orbit_password
backend:    SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/orbit
            SPRING_DATASOURCE_USERNAME=orbit_user
            SPRING_DATASOURCE_PASSWORD=orbit_password
            SPRING_JPA_HIBERNATE_DDL_AUTO=update
            AI_SERVICE_BASE_URL=http://ai-service:8000
            JWT_SECRET=orbit-docker-compose-jwt-signing-secret-key-2026
ai-service: OLLAMA_BASE_URL=http://host.docker.internal:11434
            OLLAMA_MODEL=qwen2.5-coder:7b
            OLLAMA_TIMEOUT_SECONDS="25.0"
grafana:    GF_SECURITY_ADMIN_USER=admin  GF_SECURITY_ADMIN_PASSWORD=orbit
            GF_USERS_ALLOW_SIGN_UP=false
```

### 4.3 The five Compose features worth naming

1. **`depends_on` with `condition: service_healthy`** — the backend waits for `pg_isready` to pass,
   not merely for the container to exist. Without the condition, Spring Boot race-loses against
   PostgreSQL's first-boot init.
2. **`extra_hosts: ["host.docker.internal:host-gateway"]`** — on Linux, `host.docker.internal` does
   not exist by default; this maps it. On Docker Desktop for Windows it is automatic, but the
   explicit mapping makes the Compose file portable.
3. **Named volumes** (`orbit-postgres-data`, `orbit-grafana-data`) — data survives
   `docker compose down`; only `down -v` destroys it.
4. **Read-only bind mounts (`:ro`)** — configuration is injected, never mutated by the container.
5. **`restart: unless-stopped`** — a crashed container recovers, but `docker compose stop` is
   respected.

### 4.4 What Compose deliberately does *not* run

The four demo microservices. Compose comments say so explicitly: they belong in Kubernetes, and in
Compose mode Prometheus scrapes them **on the host** at `host.docker.internal:8000-8003`. This keeps
the "target infrastructure" and the "control plane" physically separate.

Also not run: Ollama. It is a host dependency (`:11434`) because a 4 GB model download does not
belong inside an image build.

---

## 5. Networking in detail

**Embedded DNS.** Every service name on `orbit-network` resolves to its container IP. That is why
`jdbc:postgresql://postgres:5432/orbit` and `http://ai-service:8000` work with no IP addresses
anywhere.

**Port publishing vs service-to-service.** `8080:8080` means "host 8080 → container 8080". Inside the
network, `backend` is reachable at `backend:8080` regardless of publishing. Publishing is for the
operator's browser only.

**The three namespaces of "localhost":**

| Context | `localhost` means |
|---|---|
| Host browser / host Python | the host machine |
| Inside the AI container | the AI container itself |
| Inside the backend container | the backend container itself |

Which is why `OLLAMA_BASE_URL=http://host.docker.internal:11434` is not optional.

**One network or several?** ORBIT uses one bridge (`orbit-network`). Splitting into `frontend-net` and
`data-net` would be more correct for production segmentation and is a good answer to "what would you
harden first?".

---

## 6. Volumes and configuration

| Kind | Where | Survives `down`? | Editable from host? |
|---|---|---|---|
| Named volume | `orbit-postgres-data`, `orbit-grafana-data` | yes (unless `down -v`) | no (managed) |
| Bind mount, read-only | Prometheus config, Grafana provisioning, dashboard JSON, kubeconfig | n/a | yes, read-only |
| Image-baked | application code, Nginx config | yes (it is the image) | no |
| `ARG`-baked | `VITE_API_BASE_URL`, `VITE_USE_MOCK` | yes | no — rebuild to change |

**The trap:** editing `frontend/.env` does nothing to the container, because the values were inlined
at build time. Changing the API URL in a deployed UI requires `docker compose build frontend`.

---

## 7. Healthchecks: three different mechanisms

| Container | Check | Why this mechanism |
|---|---|---|
| `postgres` | `pg_isready -U orbit_user -d orbit` | The official image ships the client; asserts the server accepts connections, not just that the port is open |
| `backend` | `wget -qO- http://localhost:8080/api/v1/health \| grep -q UP` | busybox `wget` exists in Alpine; `grep` asserts the body, not just a 200 |
| `ai-service` | `python -c "urllib.request.urlopen('http://localhost:8000/ai/v1/health')"` | No curl/wget dependency added to the image |
| `frontend` | `wget -qO- http://localhost:80/` | Proves Nginx is serving the SPA shell |
| demo services | `python -c "urllib.request.urlopen('http://localhost:8000/health')"` | Same as AI; also aligns with the K8s probe contract |

**`start-period`** is the grace window before failures count. Backend uses 30 s because the JVM plus
Hibernate plus Flyway is slow to become ready; the demo services use 5 s.

**Why this matters in the viva:** a healthcheck is what turns `depends_on` from "started" into
"usable". Without `condition: service_healthy`, the backend's HikariCP pool would exhaust its retries
against a PostgreSQL that is still initialising.

---

## 8. Image hygiene

| Practice | Present? | Evidence |
|---|---|---|
| Multi-stage build | yes | all four Dockerfile families |
| Non-root user | yes | `orbituser`, `appuser` (UID 10001) |
| Fixed base-image tags | yes | `3.9.9`, `21-jre-alpine`, `3.12-slim`, `node:22-alpine`, `nginx:1.27-alpine` |
| `.dockerignore` | **no** | neither `backend/` nor `frontend/` ships one; `COPY . .` in the frontend therefore copies `node_modules` if present locally |
| Pinned pip versions | no (floors only) | `requirements.txt` uses `>=` |
| SBOM / image scanning | no | out of Phase 1 scope |

Naming `.dockerignore` as the first hardening step is a strong answer: it is a one-file change that
shrinks the build context and prevents accidental secret inclusion.

---

## 9. Commands you will actually type

```powershell
# Full stack
docker compose up --build -d
docker compose ps
docker compose logs -f backend
docker compose down            # keep volumes
docker compose down -v         # destroy data

# One service
docker compose build backend
docker compose up -d --force-recreate backend

# Shell into a container
docker compose exec backend sh
docker compose exec postgres psql -U orbit_user -d orbit -c "\dt"

# Images and cleanup
docker images | Select-String orbit
docker system df
docker builder prune

# Kind image side-loading (used by setup-kind.ps1)
kind load docker-image orbit/orders-service:v1.0.0 --name orbit-cluster
```

---

## 10. Failure catalogue (Docker-specific)

| Symptom | Cause | Fix |
|---|---|---|
| `port is already allocated` | host port in use | stop the other process, or change the left side of `ports:` |
| backend exits with `Connection refused` to Postgres | started before Postgres was ready | ensure `condition: service_healthy`; check `docker compose ps` shows healthy |
| `password authentication failed for user "orbit_user"` | volume initialised with different creds (e.g. the older `orbit_admin`) | `docker compose down -v` to re-init (destroys data) |
| `database "orbit" does not exist` | volume created by an older Compose file | `docker compose down -v`, then `up` |
| AI service returns `ollamaReachable: false` | Ollama not running on the host | `ollama serve`, then `ollama pull qwen2.5-coder:7b` |
| AI container cannot reach Ollama | `localhost` inside the container | use `host.docker.internal`; ensure `extra_hosts` is present |
| UI shows mock data in the container | `VITE_USE_MOCK` baked as `true` | rebuild with `--build-arg VITE_USE_MOCK=false` (Compose already passes it) |
| Reload on `/incidents/INC-001` gives 404 | missing SPA fallback | confirm `try_files $uri $uri/ /index.html` in the Nginx config |
| `Migration checksum mismatch` | an applied Flyway file was edited | never edit applied migrations; add `V4__<description>.sql` |
| Grafana has no dashboard | provisioning path/name mismatch | datasource must be named exactly `Prometheus`; provider path is `/var/lib/grafana/dashboards` |
| `kubectl` not found in backend | wrong image | the runtime stage installs `v1.31.4`; rebuild |
| Image build is slow every time | `COPY src` before dependency install | keep `COPY pom.xml`/`requirements.txt`/`package*.json` first |

---

## 11. Ten questions with answers

1. **Why multi-stage?** Keep compilers, caches, and source out of the runtime image.
2. **Why `COPY pom.xml` before `COPY src`?** Dependency resolution is cached against a file that
   changes rarely.
3. **Why `npm ci`?** Reproducible, lockfile-exact, fails loudly on drift.
4. **Why does the frontend need `ARG` *and* `ENV`?** `ARG` receives the value; `ENV` exposes it to
   `vite build`. Vite inlines it into the bundle.
5. **Why `host.docker.internal`?** Containers have their own loopback; the host needs an explicit name.
6. **Why `condition: service_healthy`?** "Started" is not "accepting connections".
7. **Why named volumes for Postgres?** Data must outlive the container, and Docker must own the
   permissions.
8. **Why is the frontend Nginx proxying `/api/`?** Same-origin cookies and no CORS in the production
   path.
9. **Why do demo services run outside Compose?** They are the *target* infrastructure; the control
   plane must observe from outside.
10. **What is the first hardening change you would make?** Add `.dockerignore` files and pin pip
    versions.
