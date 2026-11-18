# ORBIT Full-Stack Closed Loop Implementation Plan & Progress Tracker

> **Execution:** Follow this plan task-by-task. Maintain this document continuously by checking `[x]` after each verified subtask and updating the `## Handoff Status` at the bottom.

**Goal:** Build the complete, working full-stack implementation of ORBIT demonstrating an evidence-grounded, policy-bounded, human-approved closed loop: Intent → Evidence → Reasoning (FastAPI LangGraph AI) → Deterministic Risk/Policy → Human Approval → Controlled Execution → Fresh Post-Action Verification → Audit.

**Architecture:** 
- **AI Service (`ai-service/` on `:8000`)**: Python 3.13 + FastAPI + LangGraph state machine with prompt-injection defense and evidence-based diagnostic engine.
- **Control Plane Backend (`backend/` on `:8080`)**: Java 21 + Spring Boot 3.5.16 + persistent file-backed H2 (PostgreSQL compatible) / PostgreSQL + BCrypt/JWT auth + stateful `ClusterRuntimeService` + deterministic policy engine + controlled execution layer + post-action verification.
- **Frontend UI (`frontend/` on `:5173`)**: React 19 + TypeScript + Vite SPA communicating with the real backend via `httpApi.ts` (`VITE_USE_MOCK=false`), credential rotation gate, dynamic service registration, fault simulation, and low-level AI trace inspector.

**Tech Stack:** React 19, TypeScript, Vite, Java 21, Spring Boot 3.5.16, JPA/Hibernate, H2/PostgreSQL, Flyway, Python 3.13, FastAPI, LangGraph, Uvicorn, Playwright.

---

## Phase 0: Git Safety Baseline
- [ ] **Task 0.1: Update `.gitignore` and Create Baseline Commit**
  - Add `data/`, `venv/`, `__pycache__/`, `session-*.md`, `orbit-old-session.json`, `*.pptx`, `*.pdf`, `*.docx`, `.agents/`, `node_modules/`, `target/`, `dist/` to `.gitignore`.
  - Stage and create clean baseline commit: `chore: baseline repository before full-stack implementation`.

---

## Phase 1: Python AI Service (`ai-service/` on Port 8000)
- [ ] **Task 1.1: Project Scaffold and Dependencies**
  - Create `ai-service/requirements.txt` (`fastapi`, `uvicorn`, `pydantic`, `langgraph`, `langchain-core`, `httpx`, `pytest`).
  - Create `ai-service/app/config.py` and virtualenv setup script.
- [ ] **Task 1.2: Prompt-Injection Defense & Security Sanitizer**
  - Create `ai-service/app/security/sanitizer.py`: scans telemetry/logs/events for injection attacks (e.g. *"ignore previous instructions"*). Flags `promptInjectionDetected: true` and neutralizes payloads.
- [ ] **Task 1.3: LangGraph Diagnostic Workflow**
  - Create `ai-service/app/graph/state.py` and `ai-service/app/graph/workflow.py`: 4-node LangGraph workflow:
    - `parse_context` → `analyze_evidence` → `synthesize_diagnosis` → `plan_remediation`.
    - Handles failure categories: `CRASH_LOOP_BACKOFF`, `OOM_KILLED`, `IMAGE_PULL_BACKOFF`, `HIGH_LATENCY`.
    - Fallback heuristic reasoning engine with confidence scoring & evidence reference attribution.
- [ ] **Task 1.4: FastAPI Endpoints & Contract Adherence**
  - Create `ai-service/app/main.py`:
    - `GET /ai/v1/health`
    - `POST /ai/v1/intent`: Natural-language operational query parser.
    - `POST /ai/v1/diagnose`: LangGraph diagnostic pipeline execution.
- [ ] **Task 1.5: Unit & Contract Tests for AI Service**
  - Create `ai-service/tests/test_ai_service.py` with pytest test suite testing prompt-injection rejection, intent parsing, and diagnosis.

---

## Phase 2: Java Spring Boot Control Plane (`backend/` on Port 8080)
- [ ] **Task 2.1: Dependencies & Database Dual-Mode (H2 + PostgreSQL)**
  - Update `backend/pom.xml` to include `com.h2database:h2`, `org.springframework.security:spring-security-crypto`, and `io.jsonwebtoken:jjwt-api`, `jjwt-impl`, `jjwt-jackson`.
  - Configure `application.yml` to default to persistent file-backed H2 (`jdbc:h2:file:./data/orbitdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE`) with Flyway migrations.
- [ ] **Task 2.2: JPA Entities & Repositories for 9 Control-Plane Tables**
  - Entities: `UserEntity`, `ProjectEntity`, `ServiceEntity`, `DeploymentEntity`, `IncidentEntity`, `DiagnosisEntity`, `ActionEntity`, `ApprovalEntity`, `AuditLogEntity`.
  - Repositories: `UserRepository`, `ProjectRepository`, `ServiceRepository`, `DeploymentRepository`, `IncidentRepository`, `DiagnosisRepository`, `ActionRepository`, `ApprovalRepository`, `AuditLogRepository`.
  - Database initializer / seed data on startup (default project, default microservices, initial user `operator`).
- [ ] **Task 2.3: Encrypted Authentication, JWT & Credential Rotation**
  - Password encoding with BCrypt.
  - JWT token generation & validation with HMAC-SHA256 (`HttpOnly` cookie `ORBIT_TOKEN` + Authorization header support).
  - `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/change-credentials`, `POST /api/v1/auth/logout`.
  - AuthInterceptor / AuthFilter for protected routes.
- [ ] **Task 2.4: Stateful Cluster Runtime & Fault Injection**
  - Create `ClusterRuntimeService`: in-memory stateful Kubernetes workload simulator tracking pods, events, logs, metrics, revisions, and status.
  - `POST /api/v1/projects/{projectId}/services`: Registers new microservice and provisions live workload.
  - `POST /api/v1/services/{serviceId}/inject-fault`: Injects fault (`CRASH_LOOP_BACKOFF`, `OOM_KILLED`, `IMAGE_PULL_BACKOFF`, `HIGH_LATENCY`), generates telemetry, triggers `Incident` + `AuditLog`.
  - Real-time updates endpoint or polling state.
- [ ] **Task 2.5: Closed-Loop Orchestration, Policy Engine & Controlled Tools**
  - Implement Incident controllers: `GET /api/v1/projects/{projectId}/incidents`, `GET /api/v1/incidents/{incidentId}`, `POST /api/v1/incidents`, `POST /api/v1/incidents/intent`.
  - `POST /api/v1/incidents/{incidentId}/evidence`: Assembles evidence bundle from `ClusterRuntimeService`.
  - `POST /api/v1/incidents/{incidentId}/diagnosis`: Calls Python AI service (`http://localhost:8000/ai/v1/diagnose`), persists `DiagnosisEntity` + audit log.
  - `POST /api/v1/incidents/{incidentId}/recommendation`: Deterministic `PolicyEngine` (`scale_service` bound check: `1 <= replicas <= 5`).
  - `POST /api/v1/actions/{actionId}/simulate-policy`: Policy test endpoint.
  - `POST /api/v1/approvals/{approvalId}/approve` & `reject`.
  - `POST /api/v1/actions/{actionId}/execute`: Controlled tool execution against `ClusterRuntimeService`.
  - `POST /api/v1/actions/{actionId}/verify`: Post-action fresh verification, updates service health if resolved.
  - `GET /api/v1/incidents/{incidentId}/audit`: Chronological audit trail.
- [ ] **Task 2.6: Backend Unit & Integration Tests**
  - Auth, Policy, ClusterRuntime, and Incident workflow tests in `backend/src/test/java/com/orbit/backend/`.

---

## Phase 3: Frontend Real-Backend Integration & Low-Level Inspector (`frontend/`)
- [ ] **Task 3.1: Switch to Real Backend & First-Login Rotation Modal**
  - Set `VITE_USE_MOCK=false` in `frontend/.env`.
  - Implement first-login Credential Rotation Modal when `mustChangeCredentials: true`.
  - Add `ENCRYPTED SESSION (BCrypt + JWT)` badge in AppShell navigation.
- [ ] **Task 3.2: Dynamic Service Registration & Fault Simulation Controls**
  - Add **"Register Service"** modal on Dashboard & Services page.
  - Add **"Simulate Fault"** action dropdown on Service Details page.
- [ ] **Task 3.3: Low-Level System & AI Trace Inspector**
  - Add collapsible **"Low-Level System & AI Trace"** inspector on Incident Details page showing:
    - End-to-end pipeline stage status.
    - LangGraph execution steps, prompt-injection check, confidence score, evidence refs, and raw payloads.
- [ ] **Task 3.4: Preserve Existing Test Suite**
  - Ensure all 106 existing Vitest tests remain 100% passing.

---

## Phase 4: One-Command Launcher, Verification & Demo Script
- [ ] **Task 4.1: Launcher Script (`start-orbit.ps1`)**
  - Automate venv creation, pip install, starting `ai-service` (:8000), starting `backend` (:8080), starting `frontend` (:5173), and healthcheck polling.
- [ ] **Task 4.2: End-to-End Browser Playwright Verification**
  - Python Playwright E2E script verifying the full real-backend closed loop from first login to verified recovery.
- [ ] **Task 4.3: Presentation Demo Script (`DEMO_SCRIPT.md`)**
  - Comprehensive guide covering all aspects for live presentation.

---

## Handoff Status
- **Current Phase:** Phase 0 (Starting)
- **Active Subtask:** Task 0.1 Update `.gitignore` and Create Baseline Commit
- **Services Ready:** None yet (planning phase)
- **Tests Passing:** Vitest 106/106 passing
