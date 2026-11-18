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
- [x] **Task 0.1: Update `.gitignore` and Create Baseline Commit**
  - Add `data/`, `venv/`, `__pycache__/`, `session-*.md`, `orbit-old-session.json`, `*.pptx`, `*.pdf`, `*.docx`, `.agents/`, `node_modules/`, `target/`, `dist/` to `.gitignore`.
  - Stage and create clean baseline commit: `chore: baseline repository before full-stack implementation`.

---

## Phase 1: Python AI Service (`ai-service/` on Port 8000)
- [x] **Task 1.1: Project Scaffold and Dependencies**
  - Created `ai-service/requirements.txt` (`fastapi`, `uvicorn`, `pydantic`, `langgraph`, `langchain-core`, `httpx`, `pytest`).
- [x] **Task 1.2: Prompt-Injection Defense & Security Sanitizer**
  - Created `ai-service/app/security/sanitizer.py`: scans telemetry/logs/events for injection attacks. Flags `promptInjectionDetected: true` and neutralizes payloads.
- [x] **Task 1.3: LangGraph Diagnostic Workflow**
  - Created `ai-service/app/graph/state.py` and `ai-service/app/graph/workflow.py`: 4-node LangGraph workflow:
    - `parse_context` → `analyze_evidence` → `synthesize_diagnosis` → `plan_remediation`.
    - Handles failure categories: `CRASH_LOOP_BACKOFF`, `OOM_KILLED`, `IMAGE_PULL_BACKOFF`, `HIGH_LATENCY`.
    - Fallback heuristic reasoning engine with confidence scoring & evidence reference attribution.
- [x] **Task 1.4: FastAPI Endpoints & Contract Adherence**
  - Created `ai-service/app/main.py`:
    - `GET /ai/v1/health`
    - `POST /ai/v1/intent`: Natural-language operational query parser.
    - `POST /ai/v1/diagnose`: LangGraph diagnostic pipeline execution.
- [x] **Task 1.5: Unit & Contract Tests for AI Service**
  - Created `ai-service/tests/test_ai_service.py`: 5/5 tests passing with pytest.

---

## Phase 2: Java Spring Boot Control Plane (`backend/` on Port 8080)
- [x] **Task 2.1: Dependencies & Database Dual-Mode (H2 + PostgreSQL)**
  - Added `com.h2database:h2`, `spring-security-crypto`, and `jjwt` dependencies in `backend/pom.xml`.
  - Configured `application.yml` for persistent file-backed H2 (`jdbc:h2:file:./data/orbitdb;MODE=PostgreSQL`) with PostgreSQL override support.
- [x] **Task 2.2: JPA Entities & Repositories for 9 Control-Plane Tables**
  - Created 9 JPA entities (`UserEntity`, `ProjectEntity`, `ServiceEntity`, `DeploymentEntity`, `IncidentEntity`, `DiagnosisEntity`, `ActionEntity`, `ApprovalEntity`, `AuditLogEntity`).
  - Created 9 Spring Data JPA repositories with database initializer (`DataInitializer.java`).
- [x] **Task 2.3: Encrypted Authentication, JWT & Credential Rotation**
  - Implemented BCrypt password hashing, JWT generation (`JwtService.java`), cookie handling, and first-time rotation gate (`AuthService.java`, `AuthController.java`, `AuthInterceptor.java`).
- [x] **Task 2.4: Stateful Cluster Runtime & Fault Injection**
  - Created `ClusterRuntimeService`: stateful Kubernetes workload simulator tracking pods, events, logs, metrics, revisions, and status.
  - Implemented `POST /api/v1/projects/{projectId}/services` and `POST /api/v1/services/{serviceId}/inject-fault`.
- [x] **Task 2.5: Closed-Loop Orchestration, Policy Engine & Controlled Tools**
  - Implemented `IncidentController`, `ActionController`, `ApprovalController`, and `PolicyEngine`:
    - Deterministic policy gate (`scale_service` must have `1 <= replicas <= 5`).
    - Controlled tools execution against `ClusterRuntimeService` (`restart_service`, `rollback_deployment`, `scale_service`).
    - Post-action verification and audit logging.
- [x] **Task 2.6: Backend Unit & Integration Tests**
  - 14/14 tests passing (`mvn test` build success).

---

## Phase 3: Frontend Real-Backend Integration & Low-Level Inspector (`frontend/`)
- [x] **Task 3.1: Switch to Real Backend & First-Login Rotation Modal**
  - Set `VITE_USE_MOCK=false` in `frontend/.env`.
  - Implemented first-login Credential Rotation Modal when `mustChangeCredentials: true`.
  - Added `ENCRYPTED SESSION (BCrypt + JWT)` badge in AppShell navigation.
- [x] **Task 3.2: Dynamic Service Registration & Fault Simulation Controls**
  - Added **"Register Service"** modal on Dashboard & Services page (`RegisterServiceModal.tsx`).
  - Added **"Simulate Fault"** live failure trigger on Service Details page (`FaultInjector.tsx`).
- [x] **Task 3.3: Low-Level System & AI Trace Inspector**
  - Added collapsible **"Low-Level System & AI Trace"** inspector on Incident Details page (`AiWireInspector.tsx`) showing:
    - End-to-end pipeline stage status.
    - LangGraph execution steps, prompt-injection check, confidence score, evidence refs, and raw payloads.
- [x] **Task 3.4: Preserve Existing Test Suite**
  - All 106 existing Vitest tests remain 100% passing (`npm test`).
  - Lint clean: 0 warnings, 0 errors (`npm run lint`).
  - Build clean: `tsc -b && vite build` succeeded.

---

## Phase 4: One-Command Launcher, Verification & Demo Script
- [x] **Task 4.1: Launcher Script (`start-orbit.ps1` & `stop-orbit.ps1`)**
  - Created PowerShell background-job orchestrator starting all 3 services (`ai-service` on :8000, `backend` on :8080, `frontend` on :5173).
  - Healthcheck polling before printing the ready URL and launching browser.
- [x] **Task 4.2: End-to-End Browser Playwright Verification**
  - Created `frontend/tests/e2e/fullstack_e2e.py` verifying real-backend closed loop from login to service registration and fault injection.
  - Retained verified `frontend/tests/e2e/demo_flow.py` for mock-mode regression checks.
- [x] **Task 4.3: Presentation Demo Script (`DEMO_SCRIPT.md`)**
  - Comprehensive guide covering all 8 scenes for tomorrow's live class presentation.

---

## Handoff Status
- **Current Phase:** Phase 4 (Complete)
- **Status:** All 4 Phases Complete & Verified
- **Services Ready:** AI Service (:8000), Backend (:8080), Frontend (:5173)
- **Tests Passing:**
  - AI Service: 5/5 pytest passing
  - Backend: 14/14 Maven JUnit passing
  - Frontend: 106/106 Vitest passing, 0 lint errors, build succeeded
