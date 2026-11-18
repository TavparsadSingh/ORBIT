# ORBIT Phase 2 — Future Expansion Roadmap

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Phase:** Phase 2 — Post-MVP Expansion  
**Status:** FUTURE ROADMAP / NOT PART OF CURRENT SEMESTER COMMITMENT  
**Relationship:** Builds on the frozen Phase 1 MVP

---

## 1. Purpose

This document defines the **future expansion scope for ORBIT after Phase 1**.

Phase 1 is intentionally limited to an achievable 8–12 week MVP. Phase 2 contains capabilities that can be developed in the following semester(s) if the MVP works well and there is enough time.

Phase 2 is therefore a **roadmap, not a current implementation commitment**.

The central rule is:

> **Do not delay Phase 1 in order to implement Phase 2 features.**

The master project direction describes a progression from a stable local Kubernetes MVP toward broader capabilities such as additional failure scenarios, stronger evaluation, incident history, canary testing, fault injection, MCP integration, and research outputs.

---

## 2. Phase 2 Vision

Expand ORBIT from a working controlled recovery prototype into a more capable **research-oriented Agentic DevOps controller**.

The long-term direction is:

```text
Phase 1
Controlled single-agent recovery
        ↓
Phase 2
Broader evidence + automation + evaluation
        ↓
Future ORBIT
More capable controlled DevOps platform
```

The underlying principle remains unchanged:

> **Evidence → Reasoning → Risk/Policy → Approval → Action → Verification → Recovery/Rollback**

Phase 2 increases the breadth and sophistication of this loop without removing its safety boundaries.

---

## 3. Phase 2 Priorities

Phase 2 should be developed in the following order:

### Priority 1 — Broader failure coverage

Expand beyond the three Phase 1 scenarios.

Potential scenarios include:

- Failed readiness probe
- Invalid configuration
- High CPU
- High memory
- Dependency outage
- Failed rollout
- Incorrect environment variable
- Service unavailable
- Container startup failure
- Recoverable deployment regression
- Additional deployment/image failures

The master evaluation plan targets approximately **20–40 repeatable failure scenarios** for the stronger project outcome.

---

## 4. Stronger Observability

Expand ORBIT's evidence model to include more context.

Potential additions:

- OpenTelemetry
- Distributed traces
- Richer application telemetry
- More detailed deployment history
- CI/CD results
- Recent application changes
- Dependency information
- Cross-service evidence
- More advanced health checks

The objective is not to build a replacement observability platform.

Instead:

> **Use mature observability technologies and make ORBIT better at interpreting their evidence.**

---

## 5. Incident History and Operational Memory

Introduce persistent incident history so ORBIT can use previous operational outcomes.

Potential capabilities:

```text
Previous Incident
       ↓
Diagnosis
       ↓
Action
       ↓
Result
       ↓
Future Investigation
```

Possible future functionality:

- Similar-incident retrieval
- Previous diagnosis lookup
- Previous remediation outcomes
- Failure-pattern history
- Service-specific operational history
- Historical verification results

This should be introduced only when the Phase 1 architecture can support it cleanly.

---

## 6. Expanded Remediation Library

Phase 1 has three core remediation actions:

- Restart
- Rollback
- Bounded scaling

Phase 2 can expand the controlled tool library.

Potential actions:

- Pause rollout
- Resume rollout
- CPU adjustment
- Memory adjustment
- Configuration correction through predefined safe mechanisms
- Additional bounded scaling policies
- Other reversible deployment operations

Every new action must retain:

```text
Tool Schema
    ↓
Validation
    ↓
Risk Classification
    ↓
Policy
    ↓
Approval
    ↓
Execution
    ↓
Verification
```

High-risk infrastructure changes remain outside uncontrolled agent authority.

---

## 7. More Advanced Deployment Strategies

Potential future capabilities:

### Canary testing

```text
Deploy small percentage
        ↓
Observe
        ↓
Compare
        ↓
Continue / Stop / Rollback
```

### Additional release strategies

Potentially:

- Canary deployment
- More advanced rollout control
- Progressive delivery
- Deployment health gates

These are **future capabilities**, not Phase 1 requirements.

---

## 8. Fault Injection and Reproducible Benchmarking

A major research-oriented Phase 2 direction is a larger reproducible benchmark.

Potential tooling:

- Chaos Mesh
- Controlled fault injection
- Automated scenario generation
- Repeatable incident setup
- Automated recovery measurement

The goal is to create experiments where the same failure can be reproduced multiple times.

Example:

```text
Create Failure
      ↓
Run ORBIT
      ↓
Collect Results
      ↓
Reset Environment
      ↓
Repeat
```

This enables stronger quantitative evaluation.

---

## 9. Stronger Evaluation

Phase 2 should expand evaluation beyond the three MVP scenarios.

### Experimental systems

#### Baseline A — Traditional DevOps

```text
CI/CD + human operator + runbook
```

#### Baseline B — LLM-assisted DevOps

```text
LLM diagnosis/recommendation
+
human execution
```

#### System C — ORBIT

```text
Agentic tool calls
+
policy
+
approval
+
execution
+
verification
+
rollback
```

The objective is to compare not only whether systems solve failures, but **how safely and efficiently they do so**.

---

## 10. Phase 2 Evaluation Metrics

Potential metrics include:

### Effectiveness

- Deployment success rate
- Time to deploy
- Time to detection
- RCA accuracy
- Time to resolution
- Recovery success rate
- Rollback success rate

### Safety

- False-positive diagnosis rate
- Unnecessary-action rate
- Human interventions
- Unsafe actions proposed
- Unsafe actions blocked

### Agent performance

- Agent latency
- LLM/token cost
- Compute cost
- Number of tool calls
- Number of reasoning/verification cycles

The key principle remains:

> **A system that performs more actions is not automatically better. Safety must be evaluated alongside effectiveness.**

---

## 11. Multi-Agent Research — Optional

Phase 1 deliberately uses one primary agent.

Phase 2 may investigate whether multiple specialized agents provide measurable benefits.

Possible design:

```text
Planner Agent
      ↓
Investigator Agent
      ↓
Diagnosis Agent
      ↓
Policy / Action Agent
      ↓
Verification Agent
```

However, this should be treated as an **experimental comparison**, not an automatic architectural upgrade.

A single-agent system should remain the baseline.

The question should be:

> **Does multi-agent orchestration improve reliability, accuracy, safety, or efficiency enough to justify its complexity?**

If not, keep the simpler architecture.

---

## 12. MCP Integration — Optional

MCP may be investigated as a standardized interface for exposing tools and operational context.

Potential future tools could expose:

- Kubernetes inspection
- Deployment operations
- Evidence retrieval
- Verification
- CI/CD information

However:

> **MCP is an integration option, not a requirement for ORBIT's core identity.**

The safety model must remain independent of whether MCP is used.

---

## 13. Limited Autonomous Low-Risk Actions

Phase 2 may investigate controlled autonomy for genuinely low-risk operations.

Example:

```text
Read logs
   ↓
Read metrics
   ↓
Check health
```

Potentially, some low-risk actions could execute automatically if policy explicitly permits them.

More impactful actions should continue to require approval.

The autonomy model should remain:

```text
LOW RISK
   ↓
Potentially automatic

MEDIUM RISK
   ↓
Controlled / approval-dependent

HIGH RISK
   ↓
Blocked or explicit human approval
```

This preserves the risk-tiered autonomy principle established for ORBIT.

---

## 14. Optional Cloud Demonstration

The recommended progression is:

```text
Local Kubernetes
       ↓
Stable MVP
       ↓
Phase 2
       ↓
Optional single-cloud demonstration
```

The project should **not** begin by supporting AWS, Azure, and GCP simultaneously.

If cloud deployment is added, start with one cloud environment and keep the application Kubernetes-focused and as cloud-agnostic as practical.

---

## 15. Open-Source Expansion

Once the core system is stable, Phase 2 can prepare ORBIT for public use.

Potential work:

- Clean repository structure
- Public documentation
- Setup scripts
- Example services
- Example failure scenarios
- Reproducible evaluation scripts
- Architecture documentation
- Security documentation
- Contribution guidelines
- Issue templates
- Demo environment

The goal is:

> **A new developer should be able to clone ORBIT, follow the documentation, start the local environment, reproduce the demonstration, and understand how the system works.**

---

## 16. Research / Academic Output

A strong Phase 2 outcome can support:

- Technical report
- Research paper
- Reproducible benchmark
- Quantitative comparison
- Safety evaluation
- Architecture evaluation
- Single-agent vs multi-agent comparison

The research contribution should remain focused on the integration and evaluation of:

1. Evidence-grounded diagnosis.
2. Risk-tiered autonomy.
3. Allow-listed/reversible actions.
4. Human approval.
5. Post-action verification.
6. Rollback.
7. Reproducible Kubernetes failure scenarios.
8. Quantitative comparison of operational workflows.

The project should **not claim that Agentic DevOps itself is a new invention**.

---

## 17. Phase 2 Technology Additions

Potential additions, only when justified:

| Capability | Potential Technology |
|---|---|
| Telemetry | OpenTelemetry |
| Fault injection | Chaos Mesh |
| Tool interoperability | MCP |
| Incident retrieval | Vector/search layer if justified |
| Cloud demonstration | One selected cloud |
| Advanced release | Canary/progressive delivery tooling |
| Larger evaluation | Automated benchmark framework |

These technologies are **optional future additions**. They do not become Phase 1 dependencies.

---

## 18. Phase 2 Non-Goals

Even as ORBIT grows, it should not become:

- A replacement for GitLab.
- A replacement for Harness.
- A general-purpose cloud administrator.
- A fully unrestricted autonomous infrastructure agent.
- A custom foundation model.
- A Kubernetes scheduler.
- A new CI/CD engine.
- A new monitoring database.
- A production enterprise AIOps platform.

The master reference explicitly positions ORBIT as a focused, Kubernetes-oriented research prototype rather than a replacement for established enterprise platforms.

---

## 19. Phase 2 Entry Criteria

Phase 2 should begin only after Phase 1 is stable enough.

Recommended entry conditions:

- Phase 1 end-to-end workflow works reliably.
- Primary failure scenarios are reproducible.
- Safety controls are functioning.
- Audit history works.
- Verification works.
- Core architecture is documented.
- MVP evaluation has been completed.
- Codebase is maintainable enough for extension.

If these conditions are not met, improve Phase 1 before adding Phase 2 features.

---

## 20. Phase 2 Priority Tiers

### Tier A — Strongly Recommended

- More failure scenarios.
- Stronger evaluation.
- Incident history.
- Better evidence collection.
- More controlled remediation actions.
- Reproducible fault injection.
- Improved verification.

### Tier B — Research Expansion

- Canary testing.
- Confidence-aware decisions.
- OpenTelemetry.
- Single-agent vs multi-agent comparison.
- More advanced operational memory.
- Automated benchmark execution.

### Tier C — Optional / Advanced

- MCP integration.
- Single-cloud deployment.
- Limited low-risk autonomous actions.
- Technical paper.
- Public benchmark.
- Broader open-source ecosystem.

---

## 21. Phase 2 Definition of Success

A strong Phase 2 system should demonstrate that ORBIT can operate across a significantly broader set of reproducible Kubernetes failures while maintaining:

- Evidence-grounded diagnosis.
- Controlled actions.
- Appropriate human oversight.
- Safe policy enforcement.
- Successful recovery.
- Post-action verification.
- Measurable performance.
- Reproducible experiments.

The system should show improvement through **evidence and measurements**, not simply through the number of features added.

---

## 22. Relationship to Phase 1

```text
                  ORBIT
                    │
          ┌─────────┴─────────┐
          │                   │
       PHASE 1             PHASE 2
       8–12 weeks          Future
          │                   │
          │                   ├── More scenarios
          │                   ├── More evidence
          │                   ├── Incident history
          │                   ├── More remediation
          │                   ├── Canary
          │                   ├── Fault injection
          │                   ├── Stronger evaluation
          │                   ├── Optional multi-agent
          │                   ├── Optional MCP
          │                   └── Optional cloud
          │
          └──────────────► Foundation
```

---

## 23. Phase 2 Freeze Boundary

Phase 2 is **not a feature commitment** at the current stage.

The purpose of this document is to preserve the future direction so that:

- We do not forget ideas.
- We do not accidentally add future features to Phase 1.
- We can select the next features based on Phase 1 results.
- The project can continue across future semesters without redesigning the vision.

> **Phase 1 is the current commitment. Phase 2 is the controlled expansion path.**

---

## Final Phase 2 Statement

> **Phase 2 will expand ORBIT from a focused Kubernetes incident-recovery MVP into a broader research-oriented Agentic DevOps system through additional failure scenarios, richer evidence, incident history, expanded controlled remediation, reproducible fault injection, stronger quantitative evaluation, and selected advanced capabilities such as canary testing, multi-agent comparison, MCP, and optional cloud deployment.**
