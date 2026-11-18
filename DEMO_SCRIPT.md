# ORBIT Live Presentation & Viva Defense Script

> **Project Identity:** ORBIT is a Kubernetes-focused Agentic DevOps research prototype implementing a controlled, evidence-grounded, human-approved closed loop:
> **Intent → Evidence → Reasoning → Risk/Policy → Approval → Controlled Execution → Post-Action Verification → Audit**

---

## 1. 20-Second Transparency Disclaimer (Say This First)

> *"Before we begin the walkthrough, an architectural clarification: What you see on screen is ORBIT's complete React 19 operator console running against our documented `/api/v1` contract in mock simulation mode.*
>
> *In the full production architecture, this interface communicates directly with our Java 21 / Spring Boot control plane, which delegates diagnosis to a Python/LangGraph agent, evaluates policy against cluster guardrails, enforces human approval gates, and dispatches mutations strictly through our three allow-listed Kubernetes tools with post-action verification.*
>
> *Reasoning is never authorization, and authorization is never execution. Today's live prototype faithfully demonstrates this complete closed loop."*

---

## 2. Click-by-Click Demo Walkthrough Order

### Scene 1: The Human Approval Gate (`INC-001` — ImagePullBackOff)
- **Goal:** Prove that AI reasoning does not equal infrastructure execution.
1. From the top navigation bar, click **Incidents**.
2. Point out `INC-001` (Service: `payments`, State: `PENDING_APPROVAL`, Failure: `ImagePullBackOff`).
3. Click into `INC-001`.
4. Walk down the closed-loop cards:
   - **Card 1 (Incident Summary):** Incident ID, Service, Source: Operator.
   - **Card 2 (Evidence):** Pod events showing `ErrImagePull` / `ImagePullBackOff`.
   - **Card 3 (Diagnosis):** AI diagnosis `IMAGE_PULL_FAILURE` with 94% confidence, citing specific evidence references.
   - **Card 4 (Recommendation):** Proposed action `ROLLBACK` on `svc-payments` with `HIGH` risk level.
   - **Card 5 (Policy / Approval):** Policy PASSED (allow-listed action), Approval status: `PENDING`.
   - **Card 6 (Execution):** Notice that the Execution button is absent/locked.
5. **Key Talking Point:** *"Notice the callout in Card 5: 'A recommendation is not authorization — the action stays blocked until a human operator approves it.' Even with 94% AI confidence, zero Kubernetes mutations can occur without human sign-off."*

---

### Scene 2: Natural-Language Intent & Incident Simulation (`+ New Incident / NL Intent`)
- **Goal:** Demonstrate receiving operator intent and creating a live incident from scratch.
1. Click **Dashboard** in the top navigation.
2. Click the blue **"+ New Incident / NL Intent"** button in the header.
3. The Simulator Modal opens:
   - Point out the 3 quick chips corresponding to Phase 1's three frozen failure classes:
     - `CrashLoopBackOff (orders)`
     - `OOMKilled (payments)`
     - `ImagePull (inventory)`
4. Click the chip: **`CrashLoopBackOff (orders)`**.
5. Show the natural-language prompt field populated with:
   *"orders service is crash-looping after deploy v2.4; checkout worker lock wedged"*
6. Click **"Create & Investigate"**.
7. The app instantly routes to the newly generated incident (e.g. `INC-005`), showing its initial `INVESTIGATING` state with audit event 1 logged.

---

### Scene 3: The Complete Closed Loop Live (`INC-003` — HighLatency / Scaling)
- **Goal:** Run every stage of the 8-step closed loop live with the audience.
1. Click **Incidents** and select **`INC-003`** (`inventory`, `HighLatency`).
2. **Step 1 — Collect Evidence (Card 2):**
   - Click **"Collect Evidence"**.
   - Show the synthesized evidence bundle appearing: pod status, HTTP probe timeouts, connection pool saturation (`20/20`), and p95 latency (`812ms`).
   - Scroll to Card 8 (Audit History) — observe `Evidence Collected` appended.
3. **Step 2 — Request Diagnosis (Card 3):**
   - Click **"Run Diagnosis"**.
   - Agent returns `PERFORMANCE_DEGRADATION` with 87% confidence, linking root cause to saturated connection pools and capacity limits.
4. **Step 3 — Generate Recommendation (Card 4):**
   - Click **"Generate Recommendation"**.
   - System recommends `SCALE` (`+1 replica`) with `MEDIUM` risk level.
5. **Step 4 — Policy & Approval (Card 5):**
   - Note policy check: `PASSED` (within 1–5 replica bound).
   - Enter operator comment: *"Approved for live load mitigation."*
   - Click **"Approve"**.
   - Approval records timestamp, operator username, and comment. Audit history updates.
6. **Step 5 — Controlled Execution (Card 6):**
   - Card 6 unlocks: Click **"Execute Action"**.
   - Explain: *"This triggers the controlled tool layer (`scale_service`), which updates replica count safely. Notice the state becomes EXECUTED, but recovery is NOT declared yet."*
7. **Step 6 — Post-Action Verification & Resolution (Card 7):**
   - Click **"Verify Recovery"**.
   - System gathers fresh post-action evidence. All 4 checks turn green: Kubernetes Health `HEALTHY`, Deployment `AVAILABLE`, App Health `HEALTHY`, Metrics `STABLE`.
   - Incident transitions to `RESOLVED`!
8. **Step 7 — Chronological Audit Trail (Card 8):**
   - Show the complete 11-step audit history from incident creation to verified recovery without page refreshes.

---

### Scene 4: Safety Policy Guardrail (`BLOCKED` Fails Closed)
- **Goal:** Visually prove the core safety rule: *"The system fails closed when policies are violated."*
1. On any incident with a recommended action (or `INC-003`), look at Card 5 (Policy / Approval).
2. Point out the **"Policy Guardrail Demonstration"** box.
3. Click **"Test Policy Guardrail (Request 25 Replicas)"**.
4. Observe the immediate system response:
   - Policy check changes to **`BLOCKED`** in red danger tone.
   - Reason updates to: *"BLOCKED by cluster safety policy: Requested replica count (25) exceeds maximum safe threshold (5). System fails closed."*
   - The **Approve** button is instantly **disabled** with an explicit policy warning.
   - In Card 6, execution is strictly blocked.
5. Click **"Reset to Safe Bound (3 replicas)"** — policy restores to `PASSED` and controls unlock.
6. **Key Talking Point:** *"Even if an AI model hallucinates or an operator requests an extreme change, cluster safety policies evaluate before authorization and fail closed."*

---

### Scene 5: Verification Failure & Failsafe Handling (`INC-004` — OOMKilled)
- **Goal:** Show what happens when a remediation action does NOT fix the root cause.
1. Navigate to **`INC-004`** (`payments`, `OOMKilled`).
2. Show that Rollback was approved and executed, but Post-Action Verification **FAILED**:
   - `applicationHealth`: `DEGRADED`
   - `relevantMetrics`: `CRITICAL` (heap usage remained at 96%).
3. Point out that the incident status is marked **`FAILED`** and the service is not marked healthy.
4. Highlight the **"Re-diagnose"** button: ORBIT forces fresh evidence collection rather than blindly looping or guessing.

---

### Scene 6: Refresh Survival & "Reset Demo" Control
- **Goal:** Prove rock-solid presentation stability.
1. While on any incident page, press **F5 (Browser Refresh)**.
2. Show that the session is preserved: the operator remains logged in and all incident states remain intact in `sessionStorage`.
3. Point to the top right navigation bar and click **"Reset Demo"**.
4. Show the clean confirmation toast: *"Demo state reset: clean seed state (INC-001..INC-004) restored."*
5. All incidents and services reset back to their initial state ready for the next evaluator.

---

## 3. Defense & Viva: Top 5 Faculty Questions & Model Answers

### Q1: Why doesn't the AI agent execute `kubectl` commands directly?
> **Answer:** *"Exposing raw shell access or Kubernetes credentials to an LLM creates an unconstrained attack surface vulnerable to prompt injection, hallucinated flags, and cascading outages. In ORBIT, reasoning is strictly separated from authorization and execution. The AI agent only produces a structured recommendation schema. That recommendation must pass static policy checks, receive explicit human approval, and execute exclusively through a whitelist of three bounded tools (`restart_service`, `rollback_deployment`, `scale_service`) running with scoped ServiceAccount permissions."*

### Q2: Why is PostgreSQL the control-plane database instead of storing metrics or logs?
> **Answer:** *"PostgreSQL is ORBIT's source of truth for workflow state, incident lifecycle, policy evaluation results, human approval records, and tamper-evident audit logs. It is explicitly not a telemetry store. Kubernetes maintains cluster state, Prometheus stores time-series metrics, and logging aggregators store container logs. Storing telemetry in relational tables would create redundant, stale data; ORBIT fetches fresh telemetry on-demand when synthesizing evidence."*

### Q3: How does ORBIT prevent LLM hallucinations from causing outages?
> **Answer:** *"Through three defensive layers: First, **grounded evidence** — the diagnostic prompt includes real Kubernetes events, metrics, and logs rather than open-ended queries. Second, **strict allow-listing** — the model cannot invent recovery actions; it can only select from Phase 1 allow-listed primitives. Third, **policy gatekeepers** — every recommendation is evaluated against deterministic bounds (e.g. replica limits 1–5). If any parameter exceeds bounds, policy marks it `BLOCKED` and the system fails closed before human approval or tool execution."*

### Q4: What happens if post-action verification fails?
> **Answer:** *"Unlike naive autonomous loops that retry indefinitely, ORBIT treats verification failure as a first-class failure state (`FAILED`). If metrics remain critical or pods remain degraded, the service remains marked degraded, the incident is flagged for manual escalation, and the operator is presented with an option to re-diagnose with fresh evidence. The system never claims recovery without independent proof."*

### Q5: What is the exact role of Spring Boot vs FastAPI/LangGraph in your system?
> **Answer:** *"Spring Boot is the authoritative Control Plane. It handles authentication, role-based access control (RBAC), API endpoints, PostgreSQL persistence, policy evaluation, and audit logging. FastAPI/LangGraph acts as an isolated reasoning sidecar: Spring Boot passes the evidence bundle to LangGraph, which runs the diagnostic DAG and returns a structured JSON recommendation. LangGraph has zero direct database or Kubernetes credentials."*
