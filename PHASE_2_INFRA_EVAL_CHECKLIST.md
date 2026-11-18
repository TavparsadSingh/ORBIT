# Phase 2 (Infrastructure, Microservices, CI/CD & Quantitative Evaluation) Implementation Plan

> **Execution:** Follow this plan task-by-task within the user-authorized scope.  
> **Parallel Execution Boundary:** Do NOT touch any files under `backend/src/` or `frontend/src/`. All work is isolated to `services/`, `infrastructure/`, `backend/Dockerfile`, `ai-service/Dockerfile`, `frontend/Dockerfile`, `docker-compose.yml`, `.github/workflows/ci.yml`, `tests/evaluation/`, and this checklist.

**Goal:** Implement Phase 2 deliverables for ORBIT: 3 containerized demo microservices with Prometheus telemetry & runtime fault injection, production-grade local Kubernetes/Kind manifests with least-privilege RBAC (`SEC-07`) and Grafana dashboard, full-stack multi-stage Docker packaging, GitHub Actions CI/CD pipeline, and a comprehensive quantitative baseline evaluation suite (Baseline A vs. Baseline B vs. System C ORBIT).

**Architecture:** 
1. Microservices layer: 3 FastAPI microservices (`orders-service`, `payments-service`, `inventory-service`) instrumented with Prometheus metrics (`/metrics`), health checks (`/health`), and dynamic fault triggers (`/admin/fault`).
2. Kubernetes & Observability: Kind 3-node cluster config, `orbit-demo` namespace, least-privilege RBAC strictly bounded to Phase 1 tools (`SEC-07`), Deployments with resource requests/limits, and Prometheus/Grafana configs.
3. Containerization & CI/CD: Multi-stage Dockerfiles with unprivileged runtime users, Docker Compose orchestration for full-stack local execution, and a 4-job GitHub Actions CI workflow.
4. Evaluation Benchmark: Standalone and live benchmarking harness executing N=10 trials comparing Traditional DevOps, Raw LLM DevOps, and ORBIT Closed-Loop on detection, RCA, safety, recovery, verification, MTTD, and MTTR.

**Tech Stack:** Python 3.12/3.13, FastAPI, Prometheus client format, Kubernetes v1.30+ YAML, Kind, Docker, Nginx, GitHub Actions, Pytest, Java 21/Maven, React 19/Vite.

---

## Live Progress Checklist

### Workstream 2A: Containerized Demo Microservices (`services/`)
- [x] Task 2A.1: Implement `services/orders-service/` (`app.py`, `requirements.txt`, `Dockerfile`)
- [x] Task 2A.2: Implement `services/payments-service/` (`app.py`, `requirements.txt`, `Dockerfile`)
- [x] Task 2A.3: Implement `services/inventory-service/` (`app.py`, `requirements.txt`, `Dockerfile`)
- [x] Task 2A.4: Create `services/README.md` with endpoints and fault injection guide
- [x] Task 2A.5: Validate all 3 microservices import and pass local syntax/health checks

### Workstream 2B: Local Kubernetes, Least-Privilege RBAC & Observability (`infrastructure/`)
- [x] Task 2B.1: Create `infrastructure/kind/kind-config.yaml` (3-node cluster with port mappings)
- [x] Task 2B.2: Create `infrastructure/k8s/namespace.yaml` (`orbit-demo` namespace)
- [x] Task 2B.3: Create `infrastructure/k8s/rbac.yaml` (Threat Model `SEC-07` bounded Role & RoleBinding)
- [x] Task 2B.4: Create `infrastructure/k8s/deployments.yaml` (Deployments & Services with limits & probes)
- [x] Task 2B.5: Create `infrastructure/k8s/prometheus-config.yaml` (Scrape configuration)
- [x] Task 2B.6: Create `infrastructure/k8s/grafana-dashboard.json` (Metrics & OOM/restart dashboard)
- [x] Task 2B.7: Validate all Kubernetes YAML and JSON manifests

### Workstream 2C: Full-Stack Docker Packaging & GitHub Actions CI/CD
- [x] Task 2C.1: Create `backend/Dockerfile` (Multi-stage Maven + Eclipse Temurin 21 slim)
- [x] Task 2C.2: Create `ai-service/Dockerfile` (Python 3.12 slim, non-root user)
- [x] Task 2C.3: Create `frontend/Dockerfile` (Multi-stage Node 22 build + Nginx SPA)
- [x] Task 2C.4: Create `docker-compose.yml` (Full-stack orchestration: Postgres, Backend, AI Service, Frontend, Prometheus, Grafana)
- [x] Task 2C.5: Create `.github/workflows/ci.yml` (4 jobs: ai-service-test, backend-test, frontend-test, k8s-manifest-validate)
- [x] Task 2C.6: Validate Dockerfiles, Compose syntax, and GitHub Actions workflow syntax

### Workstream 2D: Quantitative Baseline Evaluation Benchmark (`tests/evaluation/`)
- [x] Task 2D.1: Implement `tests/evaluation/baseline_a_traditional.py` (Scripted DevOps + Manual Runbook)
- [x] Task 2D.2: Implement `tests/evaluation/baseline_b_llm_assisted.py` (Raw LLM + Unbounded Execution)
- [x] Task 2D.3: Implement `tests/evaluation/system_c_orbit.py` (ORBIT Closed Loop Controller)
- [x] Task 2D.4: Implement `tests/evaluation/run_benchmark.py` (N=10 trials across 5 scenarios, stats calculator, JSON & Markdown generator)
- [x] Task 2D.5: Execute `python tests/evaluation/run_benchmark.py --mode standalone` and verify outputs
- [x] Task 2D.6: Verify `tests/evaluation/results/latest_benchmark.json` and `tests/evaluation/EVALUATION_REPORT.md`

### Verification & Final Delivery
- [x] Task 2E.1: Run `@verification-before-completion` checks across all created files
- [x] Task 2E.2: Verify no files in `backend/src/` or `frontend/src/` were touched
- [x] Task 2E.3: Stage and commit all Phase 2 deliverables to `main` with specified message
