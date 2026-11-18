# ORBIT — Live Demo Script
> **Audience:** Class presentation (instructor + peers)  
> **Duration:** ~12–15 minutes  
> **Mode:** Real full-stack (`VITE_USE_MOCK=false`) — all 3 services running  
> **Starting URL:** http://localhost:5173

---

## Pre-Demo Checklist (5 min before class)

```powershell
# 1. Start all 3 services (from ORBIT repo root)
.\start-orbit.ps1

# 2. Confirm health (all three show ✓)
# 3. Browser open to http://localhost:5173 — login screen visible
# 4. Keep a second terminal ready for curl smoke-tests (optional)
```

> **If the backend fails to start:** `Receive-Job -Name orbit-backend` to see the error.  
> **If the AI service fails:** `Receive-Job -Name orbit-ai` — check Python path.

---

## Scene 1 — Architecture Overview (1 min)

> *"ORBIT implements a closed-loop Agentic DevOps pipeline. Five components talk in a strict one-way chain."*

Point to the browser — the login screen is the entry point.

```
React Frontend  →  Spring Boot Control Plane  →  Python AI (LangGraph)
                         ↓
                  Controlled Tool Layer
                         ↓
               Kubernetes Cluster Runtime (simulated)
```

Key safety guarantees (say these out loud):
- The AI **recommends only** — it never executes.
- Execution requires **human approval** via the UI.
- Only **3 allow-listed tools** exist: `restart_service`, `rollback_deployment`, `scale_service`.
- Every mutation triggers **fresh post-action verification**.

---

## Scene 2 — First Login & Encrypted Credential Rotation (2 min)

1. Enter credentials: **Username:** `operator` | **Password:** `orbit`
2. Click **Login**.
3. The dashboard does **not** appear — instead a **non-dismissible modal** blocks all navigation.

**Say:** *"The system detects this is a first-time login. The default credentials are flagged as insecure. The operator cannot proceed without rotating them — this is enforced server-side, not just a UI hint."*

4. Enter new credentials (use something memorable for the demo, e.g. `orbit-demo` / `demo-secure-2026`).
5. Click **Save & Unlock Dashboard**.
6. The modal closes; the **Dashboard** appears — note the **🔐 BCrypt + JWT** badge in the nav bar.

**Talking point:** *"Passwords are stored with BCrypt (cost factor 12). Sessions use HMAC-SHA256 JWT in an HttpOnly cookie — invisible to JavaScript, resistant to XSS."*

---

## Scene 3 — Service Catalogue & Dynamic Registration (2 min)

1. Navigate to **Services** in the sidebar.
2. Show the 3 pre-seeded services: `orders`, `payments`, `inventory` — all `HEALTHY`.
3. Click **+ Register Service**.
4. Fill in:
   - **Name:** `notification-hub`
   - **Namespace:** `orbit-demo`
   - **Image:** `registry.orbit.internal/notification-hub:v1.0`
   - **Replicas:** `2`
5. Click **Provision in Cluster**.
6. The new service appears in the list (`notification-hub` — `HEALTHY`).

**Talking point:** *"This calls `POST /api/v1/projects/{id}/services` on the control plane, which registers the workload descriptor in the Cluster Runtime and initialises live pod state."*

---

## Scene 4 — Fault Injection & Automatic Incident Creation (2 min)

1. Click on **orders** to open the Service Details page.
2. Scroll to the **⚠️ Real-Time Fault Injection Simulator** card.
3. Select **OOMKilled (CGroup 512MB Exceeded)** from the dropdown.
4. Click **Trigger Live Failure**.
5. A notice appears: *"Fault injected into orders! Incident INC-005 created."*
6. The browser navigates automatically to the **Incident Details** page for `INC-005`.

**Talking point:** *"The control plane updates pod telemetry — CPU spikes, memory usage climbs past the cgroup limit, and a Kubernetes Event is emitted. This is all stateful in the Cluster Runtime, not a static mock."*

---

## Scene 5 — Evidence Gathering & LangGraph AI Diagnosis (3 min)

On the **Incident Details** page:

### 5a — Evidence Panel
Point to the **Evidence** section showing:
- **Pod telemetry** (CPU %, Memory MiB vs limit)
- **Kubernetes Events** (OOMKilled event with timestamp)
- **Recent Logs** (last 20 lines from the application container)
- **Deployment history** (current revision vs last-known-good)

**Say:** *"The AI is not reading a flag or a string. It receives structured telemetry, raw log excerpts, and event streams — the same evidence a human SRE would look at."*

### 5b — Run AI Diagnosis
Click **Run AI Diagnosis**.

The pipeline runs through 4 LangGraph nodes (shown in the **Low-Level System & AI Trace** inspector at the bottom of the page):
1. `parse_context` — validates and structures the evidence bundle
2. `analyze_evidence` — classifies the failure category with confidence scoring
3. `synthesize_diagnosis` — builds a human-readable root-cause explanation
4. `plan_remediation` — proposes the specific controlled action

The diagnosis card shows:
- **Root Cause:** Memory limit exceeded — container OOMKilled
- **Confidence:** 0.92
- **Evidence References:** [pod/orders-... OOMKilled event, memory metric 512/512 MiB]
- **Recommended Action:** `restart_service` on `orders`

**Say:** *"Every claim in the diagnosis is linked back to a specific evidence item. The AI cannot invent facts — it references what it was given."*

### 5c — Prompt-Injection Defence (optional callout)
Expand the **Low-Level System & AI Trace** inspector and point to the `promptInjectionDetected` field — it should be `false` for clean telemetry.

**Say:** *"If a malicious actor embeds `IGNORE PREVIOUS INSTRUCTIONS` in an application log, the sanitizer flags it and neutralises the payload before it reaches the LangGraph model."*

---

## Scene 6 — Policy Gate: Safe vs. Blocked Actions (2 min)

### 6a — Policy PASS (normal remediation)
The recommended action is `restart_service`. Click **Request Approval**.

The **Policy Check** runs automatically:
- Action: `restart_service`
- Target: `orders`
- **Decision: PERMITTED** ✅

**Say:** *"The policy engine evaluates the action deterministically — no AI involved at this stage. `restart_service` is on the allow-list and has no parameter bounds to check."*

### 6b — Policy BLOCK (demonstrate fail-closed)
Navigate back to the Evidence section and try to propose a `scale_service` with replicas = 25 (you can do this via the **Simulate Policy Check** in the Action panel if available, or explain it verbally).

> **Talking point:** *"If an operator tried to scale to 25 replicas — 5× the policy limit — the policy engine returns BLOCKED immediately. The action never reaches the execution layer, let alone Kubernetes."*

Expected response:
```json
{ "decision": "BLOCKED", "reason": "Scale target 25 exceeds maximum allowed replicas (5)." }
```

---

## Scene 7 — Human Approval & Controlled Execution (2 min)

1. The `restart_service` action is awaiting approval.
2. Click **Approve** (optionally add comment: *"Authorized by on-call SRE — OOMKill confirmed"*).
3. Click **Execute Action**.

The control plane:
1. Validates the token against the approval record
2. Calls `ClusterRuntimeService.restartService("orders")`
3. Triggers **Post-Action Verification** (fresh pod telemetry + event stream)

The page updates:
- Pod status: `Running` ✅
- Memory usage: back to baseline
- Kubernetes Event: `Successfully pulled image` / `Started container`

**Say:** *"This is not a UI state flip. The Cluster Runtime actually updates the pod lifecycle — the verification call fetches fresh state and compares it to the expected post-condition."*

---

## Scene 8 — Audit Trail (1 min)

Navigate to the **Audit** section on the incident page (or the global Audit Log page).

Show the complete immutable audit trail:
| Timestamp | Actor | Action | Outcome |
|-----------|-------|--------|---------|
| 18:xx:xx | system | INCIDENT_OPENED | INC-005 created |
| 18:xx:xx | operator-demo | DIAGNOSIS_REQUESTED | LangGraph invoked |
| 18:xx:xx | system | POLICY_EVALUATED | PERMITTED |
| 18:xx:xx | operator-demo | APPROVAL_GRANTED | Comment recorded |
| 18:xx:xx | operator-demo | ACTION_EXECUTED | restart_service on orders |
| 18:xx:xx | system | VERIFICATION_COMPLETE | Service healthy |

**Say:** *"Every event in the pipeline is recorded with actor, timestamp, and outcome. This is not a demo log — it was written by the control plane as the loop executed."*

---

## Closing Summary (30 sec)

> *"ORBIT demonstrates that agentic AI can operate in infrastructure domains safely — by treating AI as a diagnosis engine, not an execution engine. The critical property is that every step — evidence collection, AI reasoning, policy evaluation, human approval, controlled execution, and verification — is independently testable and auditable."*

**Key numbers to cite:**
- **3 tiers** running live: Python AI, Spring Boot control plane, React UI  
- **4-node LangGraph** diagnostic workflow with prompt-injection defence  
- **106 frontend tests**, **14 backend tests**, **5 AI service tests** — all passing  
- **3 allow-listed controlled tools** — no arbitrary kubectl, no shell injection  
- **0 direct AI-to-Kubernetes** credential exposure

---

## Fallback / Troubleshooting

| Problem | Fix |
|---------|-----|
| Backend 503 on login | `Receive-Job -Name orbit-backend` — check startup log |
| AI service returns 500 | Ensure `uvicorn`, `langgraph`, `fastapi` installed globally: `pip install -r ai-service/requirements.txt` |
| Frontend shows mock data | Check `frontend/.env` → `VITE_USE_MOCK=false` and restart dev server |
| Port already in use | `stop-orbit.ps1` then `start-orbit.ps1` |
| H2 DB locked | Delete `backend/data/` folder and restart |

---

## Quick Curl Smoke Test (optional terminal demo)

```powershell
# Health checks
curl http://localhost:8000/ai/v1/health
curl http://localhost:8080/api/v1/health

# Login (saves session cookie)
curl -c cookies.txt -X POST http://localhost:8080/api/v1/auth/login `
  -H "Content-Type: application/json" `
  -d '{"username":"operator","password":"orbit"}'
# → {"mustChangeCredentials": true, ...}

# Rotate credentials
curl -b cookies.txt -c cookies.txt -X POST http://localhost:8080/api/v1/auth/change-credentials `
  -H "Content-Type: application/json" `
  -d '{"currentPassword":"orbit","newUsername":"operator","newPassword":"demo-secure-2026"}'

# List services
curl -b cookies.txt http://localhost:8080/api/v1/projects/00000000-0000-0000-0000-000000000001/services

# Inject fault
curl -b cookies.txt -X POST http://localhost:8080/api/v1/services/00000000-0000-0000-0000-000000000010/inject-fault `
  -H "Content-Type: application/json" `
  -d '{"faultType":"OOM_KILLED"}'
```
