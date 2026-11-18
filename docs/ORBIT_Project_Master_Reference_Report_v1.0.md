# ORBIT — Project Master Reference Report

**Finalized Project Context, Market Research, Scope, Architecture, Roadmap and Evaluation Plan**

**Version 1.0 — Finalized Baseline | 31 August 2026**

> **Purpose of this document:** This is the canonical project-context document for ORBIT. It consolidates the decisions, scope, architecture, research findings, market landscape, technology choices, roadmap, evaluation plan, and constraints finalized during project planning. It is intended to be uploaded to the ChatGPT Project so future conversations can use this document as the primary project reference.

---

# 1. Project Identity

## 1.1 Product Name

**ORBIT**

## 1.2 Official Academic Project Title

**ORBIT — Agentic AI-Powered Autonomous DevOps Platform for Zero-Touch Cloud-Native Microservice Deployment and Management**

## 1.3 Short Description

ORBIT is a **Kubernetes-focused Agentic DevOps research prototype** designed to help developers deploy and manage cloud-native microservices through natural-language intent, controlled CI/CD and Kubernetes operations, telemetry-driven AI diagnosis, risk-aware remediation, human approval, post-action verification, and rollback.

## 1.4 Product Vision

> **From code to cloud, ORBIT intelligently manages the application lifecycle.**

The practical vision is not to build a general-purpose replacement for enterprise DevOps platforms. The goal is to build a small, reproducible, technically rigorous system that demonstrates whether an Agentic AI controller can safely understand intent, inspect evidence, diagnose common failures, select controlled actions, execute them, and verify the result.

---

# 2. Finalized Problem Statement

Modern cloud-native applications involve multiple DevOps activities including code integration, automated testing, containerization, CI/CD, Kubernetes deployment, monitoring, and troubleshooting. Managing these activities across different tools can increase manual effort, particularly when unexpected deployment or runtime failures occur.

ORBIT proposes an Agentic AI-powered DevOps platform that integrates these activities into a controlled and intelligent workflow. The system will use deployment context, Kubernetes events, logs, metrics, and CI/CD information to assist with failure diagnosis and will perform only limited, reversible recovery actions under predefined policies and appropriate human approval.

The central engineering/research question is:

> **How can Agentic AI be integrated with cloud-native DevOps tools to automate deployment and failure recovery while ensuring that AI decisions are evidence-based, risk-controlled, human-supervised when necessary, and verified after execution?**

---

# 3. What ORBIT Is and Is Not

## 3.1 ORBIT IS

- A student-scale research and engineering prototype.
- Kubernetes-focused.
- Cloud-native and microservice-oriented.
- Agentic rather than merely chatbot-based.
- Evidence-driven for diagnosis.
- Risk-aware for infrastructure actions.
- Human-supervised for sensitive operations.
- Designed for measurable experimentation.
- Built primarily with open-source/local infrastructure where possible.

## 3.2 ORBIT IS NOT

- A claim that AI-powered DevOps is a new concept.
- A commercial replacement for GitLab, Harness, AWS, Datadog, Dynatrace, etc.
- An unrestricted autonomous cloud administrator.
- A production-grade multi-cloud platform.
- A system with unrestricted shell or Kubernetes access.
- A custom-trained foundation model.
- A full enterprise AIOps/SRE platform.

The project should avoid exaggerated claims of novelty. The defensible contribution is the **controlled integration, evidence-grounded diagnosis, risk-aware action model, verification/rollback loop, and reproducible evaluation**.

---

# 4. Why This Project Was Selected

ORBIT was selected because it combines several important modern software-engineering areas in one coherent system:

- Backend engineering
- Software architecture
- Microservices
- REST APIs
- CI/CD
- Docker
- Kubernetes
- Cloud-native development
- Observability
- Distributed systems
- LLM integration
- Agentic AI
- Tool calling
- Security and access control
- Human-in-the-loop systems
- Automated testing
- Performance/evaluation engineering

The project is intentionally challenging. The goal is not to make the easiest college project; it is to build a system that forces deeper understanding of software engineering, cloud infrastructure, AI agents, reliability, and safe automation.

---

# 5. Current Market and Technology Landscape

## 5.1 Important conclusion from market research

The original idea of "AI-powered DevOps" is **not unique**. Current products already provide substantial parts of the proposed functionality.

Therefore, ORBIT should not claim:

> "No existing solution can do this."

Instead, the project should investigate:

> **How can a smaller, vendor-agnostic, policy-bounded, evidence-driven Agentic DevOps controller be designed and evaluated reproducibly?**

## 5.2 GitLab

GitLab Duo Agent Platform currently provides multiple specialized AI agents across the software development lifecycle. Its capabilities include Agentic Chat, custom agents, planner/data-analysis agents, software-development flows, CI/CD pipeline fixing, MCP clients, custom flows, and tool-level approval policies. GitLab also tracks agent activity for audit/governance purposes.

**Implication for ORBIT:** Agentic SDLC automation and governance already exist commercially. ORBIT therefore cannot differentiate merely by "using agents." Its research focus should be controlled Kubernetes operations, evidence-grounded diagnosis, verification, rollback, and measurable safety.

## 5.3 Harness

Harness AI currently covers multiple stages of software delivery, including natural-language pipeline creation, failure/root-cause analysis, cloud-cost governance, and autonomous agents. In June 2026 Harness also announced Autonomous Worker Agents that run as pipeline steps and produce auditable outputs, using organizational context and MCP.

**Implication for ORBIT:** Enterprise autonomous DevOps is already a real market category. ORBIT should remain narrow and experimental rather than attempting to reproduce the enterprise feature set.

## 5.4 Kubernetes and kagent

Kubernetes is the foundation for ORBIT's runtime because it provides declarative management, deployment, scaling, rollback and self-healing primitives for containerized workloads.

The CNCF currently lists **kagent** as an open-source framework for running AI agents in Kubernetes. This demonstrates that AI-agent/Kubernetes integration is already an active ecosystem area.

**Implication for ORBIT:** Kubernetes-agent integration itself is not a novelty claim. ORBIT's contribution should instead focus on its bounded control loop, evidence model, safety policy, verification and experimental evaluation.

## 5.5 Observability

Prometheus is a mature open-source monitoring and alerting system based on time-series metrics. OpenTelemetry provides a vendor-neutral framework for generating, collecting and exporting telemetry such as metrics, logs and traces.

**Implication for ORBIT:** ORBIT should integrate mature observability tools rather than build a new metrics/logging platform.

---

# 6. Market Gap and Defensible Research Direction

The research identified several areas that remain meaningful engineering/research problems even though the individual technologies already exist.

## 6.1 Evidence-grounded remediation

ORBIT should not allow an LLM to make an unsupported statement such as:

> "The database is probably the problem."

Instead, the diagnosis should be tied to observable evidence:

- Kubernetes events
- Pod status
- Application logs
- Metrics
- CI/CD results
- Deployment history
- Recent application changes

Example:

> **Diagnosis:** Memory exhaustion caused repeated pod restarts.
>
> **Evidence:** Pod reported OOMKilled, memory usage exceeded the configured limit, and failures started after deployment version X.

## 6.2 Risk-tiered autonomy

Actions should be classified by risk.

**Low risk**
- Read logs
- Read metrics
- Check deployment status
- Check pod health
- Inspect CI/CD results

**Medium risk**
- Restart a deployment
- Scale within predefined limits
- Roll back a release
- Pause a rollout

**High risk**
- Delete infrastructure
- Modify permissions
- Change sensitive security configuration
- Delete data

High-risk operations should be blocked or require explicit human approval.

## 6.3 Verification after action

ORBIT should not stop after executing a command.

The control loop is:

**Detect → Diagnose → Assess Risk → Approve if required → Act → Verify → Finish / Rollback / Re-diagnose**

This makes recovery a closed-loop control problem rather than a one-shot LLM command.

## 6.4 Reversible remediation

The MVP should contain only a small remediation library of safe, reversible actions.

Initial candidates:

1. Restart deployment.
2. Scale within bounded limits.
3. Roll back a release.
4. Adjust a predefined safe resource value.
5. Pause a rollout.

## 6.5 Reproducible evaluation

ORBIT should be evaluated experimentally rather than only demonstrated.

Create a fixed collection of repeatable failure scenarios and compare:

1. Traditional scripted CI/CD + human runbook.
2. LLM-assisted diagnosis/recommendation + human execution.
3. ORBIT agentic system with tool calls, policy, approval, execution, verification and rollback.

---

# 7. Final Project Goal

The finalized goal is:

> **Build and evaluate a Kubernetes-focused Agentic DevOps prototype that converts natural-language deployment intent into controlled CI/CD and Kubernetes operations, uses application telemetry and deployment context for evidence-based failure diagnosis, and performs a limited set of policy-controlled, reversible recovery actions with human approval, post-action verification and rollback.**

---

# 8. Final MVP Scope

The MVP is intentionally limited to a scope achievable by one undergraduate student.

## 8.1 Infrastructure

- One local Kubernetes environment.
- Kind or Minikube.
- Two or three small microservices.
- Docker packaging.
- GitHub repository.
- GitHub Actions CI/CD.

## 8.2 AI

- One primary diagnosis/planning agent initially.
- Natural-language interface.
- Structured intent output.
- Tool calling.
- Evidence-aware diagnosis.
- Structured recommendations.
- Confidence/evidence reporting where practical.

## 8.3 Observability

- Kubernetes events.
- Application logs.
- Prometheus metrics.
- Grafana dashboards.
- Optional OpenTelemetry instrumentation.

## 8.4 Controlled remediation

3–5 reversible actions.

## 8.5 Safety

- Allow-listed tools.
- Schema validation.
- RBAC.
- Risk classification.
- Policy checks.
- Dry-run.
- Human approval.
- Audit log.

## 8.6 Verification

- Health checks.
- Rollout status.
- Metrics/error checks.
- Successful recovery confirmation.
- Rollback or escalation after failed verification.

---

# 9. Phase 2 Features

Only after the MVP is stable:

- Second planning/policy agent.
- Incident-history retrieval.
- Canary deployment.
- Fault injection using Chaos Mesh.
- Second LLM provider or local model.
- Small MCP tool surface.
- Limited autonomous low-risk healing.
- More advanced incident memory.

---

# 10. Explicitly Out of Scope

The following should NOT be part of the core project:

- Multi-cloud provisioning.
- AWS + Azure + GCP simultaneously.
- Unrestricted infrastructure creation.
- Unrestricted shell access.
- Autonomous IAM/security changes.
- Production-grade self-healing.
- General-purpose durable memory.
- Fully autonomous multi-agent planning.
- Custom LLM training.
- Building a new container scheduler.
- Building a new metrics database.
- Building a new general-purpose workflow engine.
- Cloud-scale observability platform.
- Reinforcement learning optimization in the MVP.

These features can be listed as future work only.

---

# 11. Final Architecture

ORBIT should use a declarative control-plane architecture with five conceptual layers.

## Layer 1 — Intent

Natural-language request is converted into a structured operation containing:

- Target application/service
- Environment
- Desired state
- Scope
- Risk class
- Expiry/validity where relevant

## Layer 2 — Evidence

Collect:

- Kubernetes API state
- Kubernetes events
- CI/CD results
- Prometheus metrics
- Logs
- Optional traces
- Deployment history
- Incident history

## Layer 3 — Reasoning

Initially:

- One LLM-powered diagnosis/planning agent.
- Structured outputs.
- Evidence retrieval.
- Tool selection.

A separate policy/executor agent is optional and should only be introduced if experiments show that separation improves safety, accuracy, latency or auditability.

## Layer 4 — Control

- Allow-listed tools.
- Schema validation.
- RBAC.
- Policy checks.
- Dry-run.
- Human approval.
- Execution.
- Audit logging.

## Layer 5 — Verification

- Health checks.
- Kubernetes rollout status.
- Error-rate checks.
- SLO/error-budget style checks where practical.
- Automatic rollback when defined verification criteria fail.

---

# 12. High-Level ORBIT Workflow

```text
Developer
    ↓
Natural-Language Request
    ↓
Intent Parser
    ↓
ORBIT Agent
    ↓
Create Plan
    ↓
Collect Evidence / Context
    ↓
Reason + Diagnose
    ↓
Risk Assessment
    ↓
Policy Check
    ↓
Human Approval if Required
    ↓
Controlled Tool Execution
    ↓
Kubernetes / CI/CD / Docker
    ↓
Observe Result
    ↓
Verify Recovery
    ↓
 ┌───────────────┐
 │               │
Success        Failure
 │               │
Finish       Rollback /
             Re-diagnose
```

---

# 13. Agent Strategy

## Initial architecture

Start with:

**One agent + deterministic tools**

This avoids unnecessary multi-agent complexity.

The agent can:

- Understand intent.
- Plan.
- Call tools.
- Observe tool results.
- Diagnose.
- Decide whether to continue.
- Produce structured explanations.

## Possible Phase 2 architecture

```text
             ORBIT
               |
       +-------+-------+
       |               |
Planner / RCA      Policy / Executor
   Agent                Agent
       |               |
       +-------+-------+
               |
        Controlled Tools
               |
        Kubernetes / CI/CD
```

The single-agent and two-agent versions can be compared experimentally under the same tool/token budget.

---

# 14. Technology Stack

## Backend

- Java 21
- Spring Boot
- Spring Security
- REST APIs
- PostgreSQL

## AI service

- Python
- FastAPI
- LangGraph or equivalent agent orchestration framework
- LLM API
- Structured outputs
- Tool calling

## Frontend

- React
- TypeScript
- Optional Tailwind CSS

## DevOps

- Git
- GitHub
- GitHub Actions
- Docker
- Kubernetes
- Kind or Minikube

## Observability

- Prometheus
- Grafana
- Optional OpenTelemetry
- Optional Loki for centralized logs

## Security/control

- Spring Security
- Kubernetes RBAC
- Allow-listed tools
- Policy engine/OPA-style checks if feasible
- Audit logs

## Phase 2

- MCP
- Chaos Mesh
- Canary deployment
- Incident retrieval
- Optional Terraform
- Optional cloud Kubernetes

---

# 15. Why Java + Spring Boot?

Java is a strong choice for the main ORBIT backend.

Spring Boot should handle the platform/control-plane responsibilities:

- Authentication.
- Authorization.
- Users.
- Projects.
- Services.
- Deployment records.
- Audit logs.
- REST APIs.
- Database operations.
- Communication with AI service.
- Integration management.

Python should be used specifically for the AI/agent layer.

This creates a clean split:

**Java/Spring Boot = Platform Brain**

**Python/FastAPI/LangGraph = Intelligence Brain**

The two services communicate through REST APIs.

---

# 16. Why Kubernetes?

Kubernetes is the core runtime environment for ORBIT because it provides the primitives needed for:

- Containerized workloads.
- Deployments.
- Scaling.
- Rollouts.
- Rollbacks.
- Health checks.
- Service discovery.
- Resource management.
- API-based state inspection.

ORBIT should use Kubernetes rather than attempt to build its own scheduler/orchestrator.

---

# 17. Why Prometheus/Grafana/OpenTelemetry?

ORBIT needs reliable evidence for diagnosis.

Prometheus provides time-series metrics and alerting. OpenTelemetry can provide vendor-neutral telemetry such as metrics, logs and traces. Grafana can visualize the collected data.

The project should focus its engineering effort on **interpreting and acting on telemetry**, not reinventing telemetry storage.

---

# 18. Software Engineering Areas Covered

ORBIT covers:

1. Software architecture.
2. Requirements engineering.
3. Backend development.
4. REST API design.
5. Microservices.
6. Database engineering.
7. Authentication and authorization.
8. CI/CD.
9. Docker/containerization.
10. Kubernetes.
11. Cloud-native development.
12. Distributed systems.
13. Observability.
14. AI/LLM integration.
15. Agentic AI.
16. Tool calling.
17. Human-in-the-loop systems.
18. Security and governance.
19. Testing.
20. Performance evaluation.
21. Reliability engineering.
22. Risk management.
23. Agile project management.

---

# 19. SDLC Decision

## Selected Model

**Agile (Scrum)**

## Why?

ORBIT combines multiple technologies and contains experimental AI components. Requirements and implementation decisions may evolve as prototypes are tested.

Agile allows:

- Incremental development.
- Short feedback cycles.
- Continuous testing.
- Controlled scope.
- Experimentation.
- Early working prototypes.
- Continuous integration.

## Proposed sprint progression

1. Requirements and architecture.
2. Backend/database/frontend foundation.
3. Docker/Kubernetes/CI/CD.
4. AI intent and deployment.
5. Monitoring and evidence collection.
6. AI diagnosis.
7. Controlled remediation.
8. Verification, rollback and evaluation.

---

# 20. Development Roadmap

## Phase 0 — Research and Architecture
**Approx. 1 week**

Deliverables:

- Requirements.
- SRS.
- Architecture.
- Threat model.
- Evaluation design.

## Phase 1 — DevOps Foundation
**Approx. 2–3 weeks**

Deliverables:

- Spring Boot backend.
- React dashboard.
- PostgreSQL.
- Docker.
- Kubernetes.
- 2–3 microservices.
- GitHub Actions.

Milestone:

> A microservice can be deployed automatically without AI.

## Phase 2 — Agentic AI Foundation
**Approx. 2–3 weeks**

Deliverables:

- LLM integration.
- Intent parser.
- Agent.
- Tool calling.
- Deployment planner.

Milestone:

> ORBIT can understand and plan a deployment request.

## Phase 3 — Observability
**Approx. 2–3 weeks**

Deliverables:

- Prometheus.
- Grafana.
- Logs.
- Kubernetes events.
- Health checks.
- Evidence collector.

Milestone:

> ORBIT can collect operational evidence and diagnose selected failures.

## Phase 4 — Controlled Remediation
**Approx. 2–3 weeks**

Deliverables:

- Policy engine.
- Risk classification.
- Allow-listed tools.
- Human approval.
- Restart.
- Scaling.
- Rollback.
- Audit logs.

Milestone:

> ORBIT can safely perform selected recovery actions.

## Phase 5 — Verification
**Approx. 1–2 weeks**

Deliverables:

- Post-action health checks.
- Recovery verification.
- Rollback on failed verification.

Milestone:

> ORBIT does not blindly trust its own action.

## Phase 6 — Evaluation
**Approx. 2–4 weeks**

Deliverables:

- 20–40 repeatable failure scenarios.
- Baseline comparison.
- Metrics.
- Results.
- Analysis.
- Final report.

---

# 21. Expected Achievements

## Minimum successful project

- Working Kubernetes deployment.
- Working CI/CD.
- Natural-language deployment request.
- Agentic tool calling.
- Monitoring.
- AI-assisted RCA.
- 3–5 controlled recovery actions.
- Human approval.
- Audit trail.
- Verification.
- Rollback.

## Strong project

In addition:

- 20–40 fault scenarios.
- Quantitative comparison.
- Safety evaluation.
- Single-agent vs two-agent comparison.
- Incident history.
- Canary testing.

## Excellent/research-oriented outcome

Potentially:

- Reproducible benchmark.
- Evidence-grounded explanations.
- Confidence-aware decisions.
- Chaos Mesh fault injection.
- MCP integration.
- Technical paper.
- Open-source reproducible repository.

---

# 22. Evaluation Plan

## Experimental systems

### Baseline A — Traditional DevOps

Scripted CI/CD + human operator/runbook.

### Baseline B — LLM-assisted DevOps

LLM diagnoses/recommends, but human executes.

### System C — ORBIT

Agentic tool calls + policy + approval + execution + verification + rollback.

## Failure scenarios

Potential scenarios:

1. Image pull failure.
2. CrashLoopBackOff.
3. Failed readiness probe.
4. Invalid configuration.
5. High CPU.
6. High memory.
7. Dependency outage.
8. Failed rollout.
9. Incorrect environment variable.
10. Service unavailable.
11. Container startup failure.
12. Recoverable deployment regression.

The target is approximately **20–40 repeatable scenarios**.

## Metrics

- Deployment success rate.
- Time to deploy.
- Number of manual steps.
- Time to detection.
- RCA accuracy.
- Time to resolution.
- Recovery success rate.
- False-positive diagnosis rate.
- Unnecessary-action rate.
- Human interventions.
- Unsafe actions proposed.
- Unsafe actions blocked.
- Rollback success.
- Agent latency.
- LLM/token cost.
- Compute cost.

A successful system is not one that "fixes more problems" by taking more unsafe actions. Safety must be measured alongside effectiveness.

---

# 23. Cost Estimate

## Target development cost

The project can largely be developed locally.

Potential cost:

**₹0–₹1,000 for early development**, mainly depending on LLM API usage.

For the complete 4–6 month project:

**approximately ₹1,000–₹5,000 target budget**, depending on LLM usage and whether optional cloud deployment is used.

## Core technologies

Most core infrastructure can be open-source/free for academic development:

- Java/Spring Boot.
- React.
- PostgreSQL.
- Docker.
- Kubernetes.
- Kind/Minikube.
- Git/GitHub.
- GitHub Actions within available usage.
- Prometheus.
- Grafana.
- OpenTelemetry.

Cloud deployment is optional.

---

# 24. Cloud Strategy

Do not begin with AWS + Azure + GCP.

The recommended progression is:

**Local Kubernetes → stable MVP → optional single-cloud demonstration**

ORBIT should remain Kubernetes-focused and as cloud-agnostic as practical.

---

# 25. Security Principles

Security is a core design constraint because ORBIT can interact with infrastructure.

Principles:

1. No unrestricted shell access to the LLM.
2. No direct arbitrary Kubernetes commands.
3. Use allow-listed tools.
4. Use structured tool schemas.
5. Apply RBAC.
6. Classify action risk.
7. Require approval for sensitive operations.
8. Maintain audit logs.
9. Support dry-run.
10. Validate inputs and outputs.
11. Keep secrets outside model context.
12. Verify actions after execution.
13. Prefer reversible actions.

---

# 26. Important Engineering Rule

> **Use mature technologies for infrastructure; build the intelligence and control logic ourselves.**

Do not build:

- A new Kubernetes scheduler.
- A new CI/CD engine.
- A new monitoring database.
- A new LLM.

Instead:

- Kubernetes provides orchestration.
- GitHub Actions provides CI/CD.
- Prometheus provides metrics.
- OpenTelemetry provides telemetry.
- LLM provides reasoning.
- ORBIT provides the intelligent control layer.

This keeps the project achievable and makes the actual contribution clearer.

---

# 27. Current Market Positioning

ORBIT should be positioned as:

> **A research-oriented, Kubernetes-focused, low-cost and vendor-agnostic Agentic DevOps prototype for evidence-grounded diagnosis and controlled recovery.**

Do not position it as:

> "A better GitLab."

Do not position it as:

> "A replacement for Harness."

Do not claim:

> "The first autonomous DevOps platform."

The market already contains mature AI/agentic DevOps capabilities.

ORBIT's value is in **focused experimentation, safety, transparency, reproducibility and evaluation**.

---

# 28. Final Research Contribution

The strongest defensible contribution is the combination of:

1. Evidence-grounded diagnosis.
2. Risk-tiered autonomy.
3. Allow-listed/reversible actions.
4. Human approval.
5. Post-action verification.
6. Rollback.
7. Reproducible Kubernetes failure benchmark.
8. Quantitative comparison of traditional, LLM-assisted and agentic workflows.
9. Optional comparison of single-agent vs multi-agent designs.

The project is therefore best described as **incrementally novel / research-oriented integration**, rather than claiming completely new underlying technology.

---

# 29. Important Current-Market Update — August 2026

The market has moved quickly toward agentic software delivery.

GitLab's current Agent Platform provides multiple agents, custom agents, multi-agent flows, CI/CD pipeline fixing, MCP clients and agent tool governance. GitLab also supports auditability around agent activity.

Harness currently markets AI capabilities across the software delivery lifecycle and announced Autonomous Worker Agents in June 2026.

CNCF currently lists kagent as an open-source framework for running AI agents in Kubernetes.

Therefore, the project baseline should be treated as **current as of 31 August 2026**, and market comparisons should be refreshed before any final paper or claim of novelty.

---

# 30. Project Documentation Language

Preferred terminology:

- **Agentic DevOps**
- **Controlled autonomy**
- **Evidence-grounded diagnosis**
- **Risk-aware remediation**
- **Human-in-the-loop**
- **Policy-controlled actions**
- **Post-action verification**
- **Reversible recovery**
- **Kubernetes-focused**
- **Research prototype**
- **Cloud-native microservices**

Avoid using "fully autonomous" or "zero-touch" to imply unrestricted production autonomy. The official title may retain "Zero-Touch" because it is the selected academic title, but the technical implementation should explicitly define zero-touch as **bounded/controlled automation**.

---

# 31. Viva/Teacher Explanation

## What is ORBIT?

> ORBIT is an Agentic AI-powered DevOps platform that helps developers deploy and manage cloud-native microservices. It can understand deployment requests, coordinate CI/CD and Kubernetes operations, monitor the application, diagnose common failures using logs and metrics, and perform controlled recovery actions with human approval and verification.

## What problem are you solving?

> The problem is not that DevOps tools don't exist. They already do. The problem is how to safely connect AI with these tools so that AI can understand what is happening, diagnose failures using actual evidence, take a controlled action, and verify whether the action actually fixed the problem.

## What is new?

> We are not claiming that AI DevOps itself is new. Our focus is on a controlled, evidence-grounded closed-loop system with risk-aware actions, human approval, verification, rollback and reproducible evaluation.

## Why Kubernetes?

> Kubernetes gives us a realistic cloud-native environment with APIs, deployments, health checks, scaling and rollback capabilities. It allows us to study AI-driven operational decisions in a controlled environment.

## Why Agentic AI?

> A normal LLM only provides an answer. An agent can interpret an objective, select tools, observe results, make another decision and continue a controlled workflow.

## Why not give the AI full access?

> Because infrastructure actions can be dangerous. ORBIT uses allow-listed tools, risk classification, policy checks, human approval and audit logging.

---

# 32. Canonical ORBIT Workflow

The following should be treated as the current reference workflow:

**Intent → Evidence → Reasoning → Risk/Policy → Approval → Action → Verification → Recovery/Rollback**

This is the core idea of ORBIT.

---

# 33. Canonical Project Statement

> **ORBIT is a Kubernetes-focused Agentic DevOps research prototype that converts natural-language deployment intent into controlled CI/CD and deployment operations, uses application and infrastructure telemetry for evidence-based failure diagnosis, and performs limited policy-controlled recovery actions with human approval, post-action verification and rollback. The system will be evaluated against traditional scripted DevOps and LLM-assisted workflows using repeatable Kubernetes failure scenarios.**

---

# 34. Decision Log — Finalized

| Decision | Final Choice |
|---|---|
| Product name | **ORBIT** |
| Official title | **ORBIT — Agentic AI-Powered Autonomous DevOps Platform for Zero-Touch Cloud-Native Microservice Deployment and Management** |
| Project type | Research + engineering prototype |
| Core environment | Kubernetes |
| Deployment environment | Local first |
| Microservices | 2–3 |
| CI/CD | GitHub Actions |
| Containerization | Docker |
| Backend | Java 21 + Spring Boot |
| AI service | Python + FastAPI |
| Agent framework | LangGraph or equivalent |
| Database | PostgreSQL |
| Monitoring | Prometheus + Grafana |
| Telemetry | Optional OpenTelemetry |
| Logs | Kubernetes logs; optional Loki |
| AI architecture | One agent initially |
| Multi-agent | Phase 2/experimental |
| Remediation | 3–5 reversible actions |
| Safety | Allow-list + RBAC + policy + approval |
| Verification | Mandatory after mutation |
| Rollback | Required for selected recovery paths |
| SDLC | Agile/Scrum |
| Core duration | ~4 months |
| Maximum student scope | ~6 months |
| Cloud | Optional, not required for MVP |
| Custom LLM | No |
| Multi-cloud | No |
| Unrestricted autonomy | No |
| Main research focus | Safe, evidence-grounded closed-loop Agentic DevOps |

---

# 35. Future Research Directions

After the core project, possible future work includes:

- Multi-cloud support.
- Advanced incident memory.
- Canary deployments.
- More sophisticated policy engines.
- MCP-based tool interoperability.
- Multi-agent consensus.
- Advanced self-healing.
- Cloud cost optimization.
- Reinforcement learning for resource decisions.
- Security-aware agent execution.
- Larger fault-injection benchmarks.
- Production-scale evaluation.

These are **future directions**, not core MVP commitments.

---

# 36. Source Register and Current References

The following sources should be used when updating the project research or making market claims:

1. GitLab Duo Agent Platform — official documentation:
   https://docs.gitlab.com/user/duo_agent_platform/

2. GitLab Agent Platform getting started:
   https://docs.gitlab.com/user/get_started/get_started_agent_platform/

3. GitLab Duo Agent Platform general availability announcement:
   https://about.gitlab.com/press/releases/2026-01-15-gitlab-announces-duo-agent-platform-general-availability/

4. Harness AI overview:
   https://developer.harness.io/docs/platform/harness-ai/overview/

5. Harness Autonomous Worker Agents announcement:
   https://www.harness.io/blog/introducing-autonomous-worker-agents

6. Kubernetes official documentation:
   https://kubernetes.io/docs/home/

7. Kubernetes concepts:
   https://kubernetes.io/docs/concepts/

8. Kubernetes API:
   https://kubernetes.io/docs/concepts/overview/kubernetes-api/

9. CNCF kagent:
   https://www.cncf.io/projects/kagent/

10. Prometheus official overview:
    https://prometheus.io/docs/introduction/overview/

11. OpenTelemetry documentation:
    https://opentelemetry.io/docs/

12. GitHub Actions documentation:
    https://docs.github.com/en/actions

13. Recent research relevant to agentic infrastructure operations:
    "Task-Aware Harness Provisioning for LLM Agents in Mission-Critical Infrastructure Operations", August 2026.

14. Recent research relevant to affordable vendor-agnostic agentic self-healing:
    "Agentic Self-Healing for Data and AI Pipelines: An Affordable Vendor-Agnostic Architecture using Open-Source Software", August 2026.

> **Research-source rule:** For future market research, prefer official product documentation for capability claims, peer-reviewed/reputable research for research claims, and independent technical/community sources for user-reported limitations. Do not treat marketing language such as "agentic" or "autonomous" as proof of a capability.

---

# 37. Final Instruction for Future ORBIT Work

When extending ORBIT, preserve the following priorities:

1. **Working system before feature count.**
2. **Safety before autonomy.**
3. **Evidence before AI conclusions.**
4. **Verification before declaring success.**
5. **Reversible actions before unrestricted actions.**
6. **Measurement before claiming improvement.**
7. **Integrate mature infrastructure rather than reinventing it.**
8. **Keep the MVP achievable by one student.**
9. **Do not claim novelty that market research does not support.**
10. **Prefer a smaller system that can be experimentally evaluated over a huge system that cannot be completed.**

**Canonical project goal:**

> **Build and evaluate ORBIT as a controlled Agentic DevOps system capable of understanding deployment intent, deploying cloud-native microservices, collecting operational evidence, diagnosing selected failures, executing limited reversible recovery actions under policy and human oversight, and verifying the outcome.**

---
