# ORBIT — Technology Stack Specification

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Phase 1 Technology Stack and Learning Map  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document records the technology choices for ORBIT Phase 1, the role of each technology, and the minimum knowledge required to implement the MVP.

The goal is not to learn every technology deeply before development.

The goal is:

```text
Learn the minimum
      ↓
Implement
      ↓
Test
      ↓
Improve
```

Technology choices should support the frozen Phase 1 architecture and the 8–12 week implementation target.

---

# 2. Phase 1 Technology Stack

```text
Frontend
    React + TypeScript

Backend / Control Plane
    Java 21 + Spring Boot

AI Service
    Python + FastAPI

Agent Orchestration
    LangGraph

Database
    PostgreSQL

Containerization
    Docker

Orchestration
    Kubernetes

Observability
    Prometheus + Grafana
    Kubernetes Events
    Application Logs

CI/CD
    GitHub Actions

Version Control
    Git + GitHub
```

The finalized project baseline uses this general technology direction, including React/TypeScript, Spring Boot, Python/FastAPI, PostgreSQL, Docker, Kubernetes, Prometheus/Grafana, and GitHub Actions. fileciteturn35file1L225-L272

---

# 3. Frontend — React + TypeScript

## Role

React is the operator-facing UI.

It presents:

```text
Dashboard
Services
Incidents
Evidence
Diagnosis
Recommendations
Approvals
Execution
Verification
Audit history
```

The UI must not directly access Kubernetes or PostgreSQL.

The architecture defines React/TypeScript as the presentation layer communicating with the Spring Boot backend. fileciteturn36file2L2140-L2155

## Minimum Learning

Learn:

```text
Components
Props
State
Hooks
Forms
API calls
Routing
Error/loading states
TypeScript interfaces/types
Basic UI composition
```

Do not spend Phase 1 time becoming an advanced React developer.

---

# 4. Backend — Java 21 + Spring Boot

## Role

Spring Boot is the main ORBIT control plane.

It handles:

```text
Authentication
Authorization
REST APIs
Incident management
Evidence coordination
AI-service communication
Policy
Approval
Tool execution coordination
Audit
Database access
```

The architecture identifies Spring Boot as the main backend/control-plane component. fileciteturn36file2L2140-L2174

## Minimum Learning

Learn:

```text
Java fundamentals
Classes/interfaces
Collections
Exceptions
Streams at a basic level
Spring Boot structure
REST controllers
Services
Dependency injection
Configuration
Validation
Spring Security basics
JPA / database access
Testing
```

---

# 5. AI Service — Python + FastAPI

## Role

The Python service hosts the AI-related application logic.

It is responsible for the AI-facing portion of the system while infrastructure authority remains with the backend/tool layer.

The architecture uses Python/FastAPI for the AI/agent service. fileciteturn36file2L2140-L2174

## Minimum Learning

Learn:

```text
Python fundamentals
Virtual environments
FastAPI basics
Request/response models
JSON
Async basics
API integration
Error handling
Logging
Environment configuration
```

---

# 6. Agent Orchestration — LangGraph

## Role

LangGraph provides the workflow/orchestration structure for the Phase 1 agent.

Conceptually:

```text
Intent
 ↓
Evidence
 ↓
Diagnosis
 ↓
Recommendation
 ↓
Tool / control boundary
 ↓
Verification
```

The project baseline identifies LangGraph as the Phase 1 agent orchestration direction. fileciteturn36file2L2156-L2167

## Minimum Learning

Learn only what the MVP requires:

```text
State
Nodes
Edges
Conditional flow
Tool invocation
Structured output
Error handling
```

Do not begin with complex multi-agent architectures.

---

# 7. Database — PostgreSQL

## Role

PostgreSQL stores ORBIT control-plane information.

Examples:

```text
Users
Projects
Services
Incidents
Diagnoses
Actions
Approvals
Audit records
Evidence metadata/references
```

PostgreSQL is the application/control-plane database, not a replacement for telemetry systems. fileciteturn41file2L2175-L2189

## Minimum Learning

Learn:

```text
Tables
Primary/foreign keys
Relationships
Indexes
Basic SQL
Transactions
Constraints
JPA/Hibernate integration
Migrations
```

---

# 8. Docker

## Role

Docker packages ORBIT services into reproducible containers.

Phase 1 services may include:

```text
Frontend
Backend
AI service
Database
Supporting services
```

The exact final container topology may evolve during implementation.

## Minimum Learning

Learn:

```text
Dockerfile
Images
Containers
Volumes
Networks
Environment variables
Docker Compose basics
Container logs
Build/run/debug
```

---

# 9. Kubernetes

## Role

Kubernetes is the target infrastructure environment for ORBIT's operational workflow.

ORBIT observes and operates on selected Kubernetes workloads.

Phase 1 focuses on a controlled local Kubernetes environment rather than production-scale cluster management.

The finalized MVP scope uses a local Kubernetes environment for the core demonstration. fileciteturn36file2L294-L346

## Minimum Learning

Learn:

```text
Cluster basics
Namespace
Pod
Deployment
Service
ReplicaSet basics
Labels/selectors
ConfigMaps/Secrets basics
Events
Logs
Resource requests/limits
Health/readiness concepts
Rollouts
RBAC
kubectl basics
```

The goal is to understand Kubernetes well enough to build and safely test ORBIT's three controlled remediation operations.

---

# 10. Prometheus

## Role

Prometheus provides metrics used as operational evidence.

Phase 1 uses metrics primarily for:

```text
Diagnosis
+
Verification
```

Potential evidence includes:

```text
CPU
Memory
Restart-related signals
Request/error indicators where available
Resource utilization
```

The exact metric set depends on the demo workload.

---

# 11. Grafana

## Role

Grafana provides a human-readable visualization of operational metrics.

It is primarily an observability/operator tool.

ORBIT should consume relevant metrics through the appropriate backend/evidence path rather than treating Grafana as the underlying metric database.

The finalized architecture includes Prometheus/Grafana in the observability stack. fileciteturn36file2L2208-L2220

---

# 12. Kubernetes Events and Application Logs

These are important evidence sources.

```text
Kubernetes Events
    ↓
Infrastructure state/context

Application Logs
    ↓
Application-level failure/context
```

Together with metrics and workload state, they provide the evidence used by the diagnosis workflow.

---

# 13. Git + GitHub

## Role

Git provides version control.

GitHub provides repository hosting and collaboration/open-source infrastructure.

Use Git from the beginning.

Recommended minimum workflow:

```text
main
  ↓
feature branch
  ↓
commit
  ↓
pull request
  ↓
review/test
  ↓
merge
```

The exact branching strategy may remain lightweight during the semester.

---

# 14. GitHub Actions

## Role

GitHub Actions provides CI/CD automation.

Phase 1 CI/CD should at minimum support:

```text
Build
Test
Validate
Package
```

Deployment automation can be introduced progressively according to the development roadmap.

The project baseline identifies GitHub Actions for CI/CD. fileciteturn36file2L2200-L2207

---

# 15. Technology Boundaries

The technologies have distinct responsibilities.

```text
React
   ↓
Presentation

Spring Boot
   ↓
Control Plane

Python / FastAPI
   ↓
AI Service

LangGraph
   ↓
Agent Workflow

PostgreSQL
   ↓
Control-Plane Data

Prometheus / Logs / Events
   ↓
Operational Evidence

Kubernetes
   ↓
Infrastructure

Docker
   ↓
Packaging / Local Services

GitHub Actions
   ↓
CI/CD
```

This separation should remain clear during implementation.

---

# 16. Technology Learning Priority

Because the project must be learned and implemented within 8–12 weeks, learning priority should follow implementation dependency.

## Priority 1 — Must Learn Early

```text
Git/GitHub
Java + Spring Boot
REST APIs
PostgreSQL
Docker
Kubernetes basics
```

These form the implementation foundation.

---

## Priority 2 — Learn While Building

```text
React + TypeScript
Python + FastAPI
Prometheus
Grafana
GitHub Actions
```

Do not wait to master them before starting development.

---

## Priority 3 — Learn Just Before AI Integration

```text
LLM API concepts
Structured outputs
Tool calling
LangGraph
Prompt design
Agent workflow
AI failure handling
```

This keeps AI work grounded in the already-working backend and infrastructure.

---

# 17. Recommended Learning Order

```text
Week 1
Git + Java/Spring Boot + REST

        ↓

Week 2
PostgreSQL + Docker

        ↓

Week 3
Kubernetes fundamentals

        ↓

Week 4
React + TypeScript basics

        ↓

Week 5
Prometheus + Grafana + logs/events

        ↓

Week 6
Python + FastAPI + LLM integration

        ↓

Week 7
LangGraph + structured agent workflow

        ↓

Week 8+
Integration
Testing
Security
Verification
```

This is a learning sequence, not a rigid requirement that every topic be completed before moving forward.

---

# 18. Technology Selection Principles

A Phase 1 technology should be retained when it:

```text
Supports the frozen architecture
AND
Can be learned within the semester
AND
Has a clear role
AND
Does not create unnecessary complexity
```

A new technology should not be introduced simply because it is popular or interesting.

---

# 19. What We Are Deliberately NOT Adding

Phase 1 should avoid unnecessary technology expansion.

Examples:

```text
No second frontend framework
No second backend framework
No multi-agent framework stack
No separate workflow engine unless required
No custom vector database unless required
No large data platform
No service mesh
No multi-cloud infrastructure
No unnecessary message broker
```

If a new technology becomes necessary, record the decision in `DECISION_LOG.md`.

---

# 20. Development Environment

The development environment should support:

```text
Code editor / IDE
Git
Java 21
Maven/Gradle as selected by the implementation
Python
Node.js
Docker
Local Kubernetes
kubectl
PostgreSQL access
Prometheus/Grafana access
```

Exact versions and installation instructions should be recorded in the repository setup documentation once implementation begins.

---

# 21. Technology Acceptance Criteria

The Phase 1 stack is ready when:

```text
[ ] Frontend can run locally.
[ ] Spring Boot backend can run locally.
[ ] Python AI service can run locally.
[ ] PostgreSQL is accessible.
[ ] Docker services can be built/run.
[ ] Local Kubernetes environment works.
[ ] Prometheus is collecting required metrics.
[ ] Grafana can display required metrics.
[ ] Kubernetes logs/events can be inspected.
[ ] GitHub Actions can build/test the project.
[ ] Backend can communicate with AI service.
[ ] Backend can communicate with required infrastructure/evidence sources.
```

---

# 22. Final Technology Principle

> **Use the smallest technology stack that can reliably demonstrate the ORBIT closed loop.**

The Phase 1 stack exists to enable:

```text
Build
 ↓
Observe
 ↓
Diagnose
 ↓
Recommend
 ↓
Approve
 ↓
Act
 ↓
Verify
```

Technology is the means.

The working, safe, evidence-grounded ORBIT workflow is the goal.
