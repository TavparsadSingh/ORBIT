#!/usr/bin/env python3
"""
ORBIT Gate 4 End-to-End Acceptance Runner.

Drives the Intent -> Evidence -> Reasoning -> Control -> Verification loop against a
running ORBIT control plane and a local Kind cluster, and reports truthfully on what
it could and could not verify.

Design rules enforced by this file (see README.md):

* Exactly one result row per acceptance step. The step list is the single source of
  truth for both execution and the "x/y steps" summary, so the report can never show
  more rows than steps.
* A step is PASS only when every check in it was executed and passed. Unverifiable
  claims are BLOCKED, never PASS.
* Dry run (the default) performs no mutation at all: no namespace, no workload, no
  incident, no approval, no execution, no cleanup. It needs no credentials.
* `--apply` is required for mutations. Cleanup deletes only resources this run created.
* Recovery is only ever requested through ORBIT's approval/action API. The runner
  never runs a recovery `kubectl` command.
* Credentials, bearer tokens and kubeconfig contents are never printed or persisted.

API contracts in this file were read from the backend and AI service source at
SOURCE_BASELINE_COMMIT. Known gaps are listed in SOURCE_CONTRACT_BLOCKERS and are
reported, not worked around.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence

# =============================================================================
# Constants
# =============================================================================

SOURCE_BASELINE_COMMIT = "c5272e275511ef06b85b86b9d2732d6afe2fd9f5"

DEFAULT_KIND_CLUSTER = os.getenv("KIND_CLUSTER", "orbit-cluster")
DEFAULT_API_URL = os.getenv("ORBIT_API_URL", "http://localhost:8080/api/v1")
DEFAULT_AI_URL = os.getenv("ORBIT_AI_URL", "http://localhost:8000")

NAMESPACE_PREFIX = "orbit-gate4"
NAMESPACE_RE = re.compile(r"^orbit-gate4-[a-z0-9]([-a-z0-9]{0,40}[a-z0-9])?$")
CLUSTER_RE = re.compile(r"^[a-z0-9]([-a-z0-9]{0,50}[a-z0-9])?$")

# Namespaces this runner must never create, mutate or delete.
SAFETY_DENY_NAMESPACES = frozenset({
    "default",
    "kube-system",
    "kube-public",
    "kube-node-lease",
    "orbit-demo",
})

# KubernetesClusterAdapter.DEFAULT_NAMESPACE. The live adapter refuses every other
# namespace, which is why a disposable namespace cannot be driven through ORBIT yet.
ADAPTER_PERMITTED_NAMESPACE = "orbit-demo"

# PolicyEngine allow-list (SCALE 1..5, ROLLBACK revision >= 1, RESTART no parameters).
ALLOWED_ACTION_TYPES = frozenset({"RESTART", "SCALE", "ROLLBACK"})
MIN_REPLICAS = 1
MAX_REPLICAS = 5

TEST_DEPLOYMENT = "orbit-gate4-test"
IMAGE_V1 = "nginx:1.25-alpine"
IMAGE_V2 = "nginx:999.999-nonexistent"

ACTION_ID_RE = re.compile(r"^action-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
APPROVAL_ID_RE = re.compile(r"^app-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
INCIDENT_ID_RE = re.compile(r"^INC-\d+$")
VERIFICATION_ID_RE = re.compile(r"^verify-[0-9a-f]{8}$")

# Audit labels written by the backend source (see the audit-emit call sites).
REQUIRED_AUDIT_LABELS = (
    "INCIDENT_CREATED",
    "EVIDENCE_COLLECTED",
    "DIAGNOSIS_COMPLETED",
    "RECOMMENDATION_CREATED",
    "ACTION_APPROVED",
    "ACTION_EXECUTED",
    "VERIFICATION_COMPLETED",
)

EXIT_VERIFIED = 0
EXIT_FAILED = 1
EXIT_INCOMPLETE = 2
EXIT_BLOCKED = 3
EXIT_SAFETY_VIOLATION = 4


# =============================================================================
# Errors
# =============================================================================

class SafetyViolation(RuntimeError):
    """The request would violate a hard safety rule. Never retried, never overridden."""


class PreconditionError(RuntimeError):
    """A step cannot be attempted. Recorded as BLOCKED, not as a failure of ORBIT."""


class DryRunViolation(RuntimeError):
    """A mutating call was attempted during a dry run. This is a runner bug."""


# =============================================================================
# Status model
# =============================================================================

class Status:
    PASS = "PASS"
    FAIL = "FAIL"
    BLOCKED = "BLOCKED"
    NOT_RUN = "NOT_RUN"


class Overall:
    VERIFIED = "VERIFIED"
    FAILED = "FAILED"
    BLOCKED = "BLOCKED"
    INCOMPLETE = "INCOMPLETE"
    SAFETY_VIOLATION = "SAFETY_VIOLATION"


# =============================================================================
# Redaction
# =============================================================================

class Redactor:
    """Removes known secret values from any text before it is printed or persisted."""

    MASK = "***REDACTED***"

    def __init__(self) -> None:
        self._secrets: List[str] = []

    def add(self, value: Optional[str]) -> None:
        if value and len(value) >= 4 and value not in self._secrets:
            self._secrets.append(value)

    def __call__(self, text: Any) -> str:
        out = "" if text is None else str(text)
        # Longest first so a token that contains another secret is fully masked.
        for secret in sorted(self._secrets, key=len, reverse=True):
            out = out.replace(secret, self.MASK)
        return out

    def scrub(self, value: Any) -> Any:
        if isinstance(value, str):
            return self(value)
        if isinstance(value, dict):
            return {k: self.scrub(v) for k, v in value.items()}
        if isinstance(value, (list, tuple)):
            return [self.scrub(v) for v in value]
        return value


# =============================================================================
# Namespace safety
# =============================================================================

def generate_namespace() -> str:
    return f"{NAMESPACE_PREFIX}-{uuid.uuid4().hex[:8]}"


def validate_namespace(name: str) -> str:
    """Return a validated disposable namespace or raise SafetyViolation."""
    if not name or not name.strip():
        raise SafetyViolation("Namespace must not be empty.")
    candidate = name.strip()
    if candidate.lower() in SAFETY_DENY_NAMESPACES:
        raise SafetyViolation(
            f"Refusing to use protected namespace '{name}'. "
            f"Gate 4 requires a disposable namespace; '{ADAPTER_PERMITTED_NAMESPACE}' is never a target."
        )
    if candidate != candidate.lower():
        raise SafetyViolation(
            f"Refusing namespace '{name}': Kubernetes namespaces must be lowercase. "
            "The runner does not silently rewrite the requested name."
        )
    if not NAMESPACE_RE.match(candidate):
        raise SafetyViolation(
            f"Refusing namespace '{name}': must match {NAMESPACE_RE.pattern} "
            f"(a disposable '{NAMESPACE_PREFIX}-*' namespace)."
        )
    return candidate


def validate_cluster_name(name: str) -> str:
    if not name or not CLUSTER_RE.match(name):
        raise SafetyViolation(f"Refusing invalid Kind cluster name '{name}'.")
    return name


# =============================================================================
# Time helpers
# =============================================================================

def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def parse_iso(value: Any) -> Optional[datetime]:
    if not isinstance(value, str) or not value.strip():
        return None
    text = value.strip()
    if text.endswith("Z"):
        text = text[:-1] + "+00:00"
    try:
        parsed = datetime.fromisoformat(text)
    except ValueError:
        return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed


# =============================================================================
# Contract gaps read from source
# =============================================================================

@dataclass(frozen=True)
class ContractBlocker:
    id: str
    summary: str
    evidence: str
    consequence: str
    blocks_apply: bool = False


SOURCE_CONTRACT_BLOCKERS: Sequence[ContractBlocker] = (
    ContractBlocker(
        id="namespace-policy",
        summary=(
            "KubernetesClusterAdapter hard-restricts registered workloads and every kubectl "
            f"operation to namespace '{ADAPTER_PERMITTED_NAMESPACE}'."
        ),
        evidence=(
            "backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java:"
            "57 (DEFAULT_NAMESPACE), 377-380 (registerWorkload), 1093-1099 (namespace)"
        ),
        consequence=(
            "POST /projects/{id}/services throws IllegalArgumentException -> HTTP 500 for any "
            "disposable namespace, so a live run cannot register or operate on an isolated "
            "workload. --apply is refused before the first mutation."
        ),
        blocks_apply=True,
    ),
    ContractBlocker(
        id="service-health-provenance",
        summary=(
            "Service health provenance (source/stale/reason) is internal and not exposed by any "
            "controller response."
        ),
        evidence=(
            "backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java:27 "
            "(getHealthSnapshot has no controller caller); "
            "ServiceController.java:97-101 builds ServiceHealthDto; "
            "ProjectServiceDto.java:137-155 exposes only readyReplicas/restartsLastHour/lastScannedAt"
        ),
        consequence=(
            "The runner cannot prove that a service-level HEALTHY reading came from Kubernetes "
            "rather than a cached or simulated value. Live-health provenance is reported BLOCKED."
        ),
    ),
    ContractBlocker(
        id="agent-chat-endpoints",
        summary=(
            "The Ask Orbit conversational endpoints called by the frontend do not exist in the "
            "backend or the AI service."
        ),
        evidence=(
            "frontend/src/services/api/httpApi.ts:74,77 calls GET /ai/providers and POST /agent/chat; "
            "no AgentController exists in backend/src/main/java/com/orbit/backend/controller/; "
            "ai-service/app/main.py exposes only /ai/v1/health, /ai/v1/intent and /ai/v1/diagnose"
        ),
        consequence=(
            "The conversational investigation step cannot be verified and is reported BLOCKED. "
            "The runner does not invent the missing contract."
        ),
    ),
)


# =============================================================================
# Result model
# =============================================================================

@dataclass
class Check:
    name: str
    status: str
    expected: str
    observed: str


@dataclass
class StepResult:
    step_id: str
    title: str
    status: str
    summary: str
    checks: List[Check] = field(default_factory=list)
    gap: Optional[str] = None
    started_at: str = ""
    finished_at: str = ""


class StepBuilder:
    """Collects checks for one acceptance step and derives the step status."""

    def __init__(self, step_id: str, title: str, dry_run: bool) -> None:
        self.step_id = step_id
        self.title = title
        self.dry_run = dry_run
        self.checks: List[Check] = []
        self.gap: Optional[str] = None
        self.started_at = utc_now()

    # -- check recorders ----------------------------------------------------
    def expect(self, name: str, ok: bool, expected: str, observed: Any) -> bool:
        self.checks.append(Check(
            name=name,
            status=Status.PASS if ok else Status.FAIL,
            expected=expected,
            observed=short(observed),
        ))
        return bool(ok)

    def blocked(self, name: str, expected: str, observed: Any, gap: str) -> None:
        self.gap = gap if self.gap is None else self.gap
        self.checks.append(Check(name=name, status=Status.BLOCKED, expected=expected, observed=short(observed)))

    def not_run(self, name: str, planned: str) -> None:
        self.checks.append(Check(name=name, status=Status.NOT_RUN, expected=planned, observed="not executed"))

    def note(self, name: str, detail: Any) -> None:
        """Record an observation that is neither a pass nor a failure."""
        self.checks.append(Check(name=name, status=Status.PASS, expected="observation recorded", observed=short(detail)))

    # -- status derivation --------------------------------------------------
    def status(self) -> str:
        statuses = [c.status for c in self.checks]
        if Status.FAIL in statuses:
            return Status.FAIL
        if Status.BLOCKED in statuses:
            return Status.BLOCKED
        if not statuses:
            return Status.NOT_RUN
        if all(s == Status.NOT_RUN for s in statuses):
            return Status.NOT_RUN
        if Status.NOT_RUN in statuses:
            return Status.NOT_RUN
        return Status.PASS

    def finish(self, summary: str) -> StepResult:
        return StepResult(
            step_id=self.step_id,
            title=self.title,
            status=self.status(),
            summary=summary,
            checks=self.checks,
            gap=self.gap,
            started_at=self.started_at,
            finished_at=utc_now(),
        )


def short(value: Any, limit: int = 400) -> str:
    if isinstance(value, (dict, list)):
        try:
            text = json.dumps(value, default=str, sort_keys=True)
        except (TypeError, ValueError):
            text = str(value)
    else:
        text = "" if value is None else str(value)
    text = " ".join(text.split())
    return text if len(text) <= limit else text[: limit - 3] + "..."


# =============================================================================
# CLI / process adapters
# =============================================================================

@dataclass
class CmdResult:
    code: int
    stdout: str
    stderr: str

    @property
    def ok(self) -> bool:
        return self.code == 0

    def as_json(self) -> Optional[Any]:
        try:
            return json.loads(self.stdout)
        except (TypeError, ValueError):
            return None


@dataclass
class HttpResponse:
    status_code: int
    data: Any
    error: Optional[str] = None

    @property
    def ok(self) -> bool:
        return 200 <= self.status_code < 300


class Kubectl:
    """Read-only by default. Every mutating call passes mutate=True and is guarded."""

    def __init__(self, context: str, guard, redact: Redactor, timeout: int = 120) -> None:
        self.context = context
        self._guard = guard
        self._redact = redact
        self.timeout = timeout
        self.mutations: List[str] = []

    def run(
        self,
        args: Sequence[str],
        *,
        mutate: bool = False,
        stdin: Optional[str] = None,
        timeout: Optional[int] = None,
        namespace: Optional[str] = None,
    ) -> CmdResult:
        if mutate:
            self._guard("kubectl " + " ".join(args[:3]))
        cmd = ["kubectl", "--context", self.context]
        if namespace:
            cmd.extend(["-n", namespace])
        cmd.extend(args)
        try:
            proc = subprocess.run(
                cmd,
                input=stdin,
                capture_output=True,
                text=True,
                timeout=timeout or self.timeout,
            )
            result = CmdResult(proc.returncode, proc.stdout.strip(), proc.stderr.strip())
        except subprocess.TimeoutExpired:
            result = CmdResult(-1, "", "timeout")
        except OSError as exc:
            result = CmdResult(-1, "", f"{type(exc).__name__}: {exc}")
        if mutate:
            self.mutations.append(" ".join(args[:3]))
        return CmdResult(result.code, self._redact(result.stdout), self._redact(result.stderr))


class ApiClient:
    """Thin JSON client. Never logs headers, tokens or credentials."""

    def __init__(self, base_url: str, guard, redact: Redactor, session=None, timeout: int = 30) -> None:
        self.base_url = base_url.rstrip("/")
        self._guard = guard
        self._redact = redact
        self.timeout = timeout
        self._session = session
        self._token: Optional[str] = None

    # -- session ------------------------------------------------------------
    def _get_session(self):
        if self._session is None:
            import requests  # imported lazily so tests need no network stack
            self._session = requests.Session()
        return self._session

    def set_token(self, token: Optional[str]) -> None:
        self._token = token
        if token:
            self._redact.add(token)

    @property
    def authenticated(self) -> bool:
        return bool(self._token)

    # -- requests -----------------------------------------------------------
    def request(
        self,
        method: str,
        path: str,
        *,
        json_body: Optional[Dict[str, Any]] = None,
        params: Optional[Dict[str, Any]] = None,
        mutate: bool = False,
        timeout: Optional[float] = None,
    ) -> HttpResponse:
        if mutate:
            self._guard(f"{method} {path}")
        url = f"{self.base_url}/{path.lstrip('/')}"
        headers = {"Accept": "application/json"}
        if self._token:
            headers["Authorization"] = f"Bearer {self._token}"
        try:
            session = self._get_session()
            resp = session.request(
                method,
                url,
                json=json_body,
                params=params,
                headers=headers,
                timeout=timeout or self.timeout,
            )
        except Exception as exc:  # connection refused, DNS, timeout, TLS
            return HttpResponse(-1, None, self._redact(f"{type(exc).__name__}: {exc}"))
        payload: Any
        try:
            payload = resp.json()
        except Exception:
            payload = {"raw": self._redact(resp.text[:500])}
        return HttpResponse(resp.status_code, payload, None)


# =============================================================================
# Acceptance plan (single source of truth for the "x/y steps" summary)
# =============================================================================

@dataclass(frozen=True)
class PlanStep:
    index: int
    step_id: str
    title: str
    method: str
    summary: str


PLAN: Sequence[PlanStep] = (
    PlanStep(1, "prerequisites", "Prerequisites & authentication", "step_01_prerequisites",
             "Cluster, API and AI service reachable; operator authenticated"),
    PlanStep(2, "target_setup", "Disposable namespace & least-privilege RBAC", "step_02_target_setup",
             "Isolated namespace with bounded operator RBAC"),
    PlanStep(3, "deploy_workload_v1", "Deploy healthy workload (v1)", "step_03_deploy_workload",
             f"{TEST_DEPLOYMENT} running {IMAGE_V1} with ready replicas"),
    PlanStep(4, "register_service", "Register workload with ORBIT", "step_04_register_service",
             "POST /projects/{id}/services and verify it appears in the service list"),
    PlanStep(5, "live_health", "Live health observation", "step_05_live_health",
             "Service reports HEALTHY from a real observation"),
    PlanStep(6, "cause_failure", "Real failure injection", "step_06_cause_failure",
             f"Deployment moved to {IMAGE_V2}; pods fail to pull"),
    PlanStep(7, "investigate", "Open incident", "step_07_investigate",
             "POST /incidents returns INC-### in INVESTIGATING"),
    PlanStep(8, "collect_evidence", "Collect evidence", "step_08_collect_evidence",
             "Evidence bundle comes from the live Kubernetes adapter"),
    PlanStep(9, "ask_orbit", "Conversational investigation", "step_09_ask_orbit",
             "Ask Orbit chat endpoint available and usable"),
    PlanStep(10, "diagnose", "AI diagnosis", "step_10_diagnose",
             "Model-backed diagnosis with evidence references"),
    PlanStep(11, "recommend", "Recommendation & policy", "step_11_recommend",
             "Allow-listed action with approval required"),
    PlanStep(12, "approve", "Human approval", "step_12_approve",
             "Approval recorded and action/incident move to APPROVED"),
    PlanStep(13, "execute", "Controlled recovery", "step_13_execute",
             "Action executed through the ORBIT API only"),
    PlanStep(14, "verify_and_audit", "Fresh verification & audit", "step_14_verify_and_audit",
             "Fresh KUBERNETES verification plus complete audit trail"),
)

TOTAL_STEPS = len(PLAN)


# =============================================================================
# Runner
# =============================================================================

class Gate4Runner:
    def __init__(
        self,
        *,
        apply: bool,
        namespace: Optional[str],
        verbose: bool,
        cluster: str,
        api_url: str,
        ai_url: str,
        poll_timeout: int,
        output_path: Optional[Path],
        api_session=None,
    ) -> None:
        self.apply = bool(apply)
        self.dry_run = not self.apply
        self.verbose = verbose
        self.cluster = validate_cluster_name(cluster)
        self.api_url = api_url
        self.ai_url = ai_url
        self.poll_timeout = max(1, int(poll_timeout))
        self.output_path = output_path

        self.namespace = validate_namespace(namespace or generate_namespace())

        self.redact = Redactor()
        self.kubectl = Kubectl(f"kind-{self.cluster}", self._guard, self.redact)
        self.api = ApiClient(self.api_url, self._guard, self.redact, session=api_session)
        self.ai = ApiClient(self.ai_url, self._guard, self.redact, session=api_session)

        self.steps: List[StepResult] = []
        self.created: List[Dict[str, str]] = []
        self.mutations: List[str] = []
        self.contract_blockers: List[ContractBlocker] = list(SOURCE_CONTRACT_BLOCKERS)
        self.halt_reason: Optional[str] = None

        self.project_id: Optional[str] = None
        self.service_id: Optional[str] = None
        self.incident_id: Optional[str] = None
        self.action_id: Optional[str] = None
        self.approval_id: Optional[str] = None
        self.executed_at: Optional[str] = None
        self.verification: Optional[Dict[str, Any]] = None

    # -- guards -------------------------------------------------------------
    def _guard(self, label: str) -> None:
        if self.dry_run:
            raise DryRunViolation(f"Mutating call attempted during dry run: {label}")
        self.mutations.append(label)

    def _require_apply(self, b: StepBuilder, planned: str) -> bool:
        """In dry-run, record the planned action and return False."""
        if self.dry_run:
            b.not_run("dry_run_guard", planned)
            return False
        return True

    def record_created(self, kind: str, name: str, namespace: Optional[str] = None) -> None:
        self.created.append({"kind": kind, "name": name, "namespace": namespace or self.namespace})

    # -- logging ------------------------------------------------------------
    def log(self, message: str) -> None:
        print(self.redact(message))

    def log_step(self, step: PlanStep) -> None:
        print(f"\n>>> Step {step.index}/{TOTAL_STEPS}: {step.title}")

    # -----------------------------------------------------------------------
    # Step 1
    # -----------------------------------------------------------------------
    def step_01_prerequisites(self, b: StepBuilder) -> None:
        if shutil.which("kubectl") is None:
            b.blocked("kubectl_present", "kubectl on PATH", "not found",
                      "kubectl is required to create and inspect the disposable workload.")
            return

        nodes = self.kubectl.run(["get", "nodes", "-o", "name"], timeout=30)
        b.expect("cluster_reachable", nodes.ok,
                 f"kubectl --context kind-{self.cluster} get nodes succeeds",
                 nodes.stderr or nodes.stdout)

        if nodes.ok:
            version = self.kubectl.run(["version", "--client", "-o", "json"], timeout=30)
            payload = version.as_json() if version.ok else None
            client = ""
            if isinstance(payload, dict):
                client = payload.get("clientVersion", {}).get("gitVersion", "")
            b.expect("kubectl_client_version", bool(client), "client version reported", client or "unavailable")

        health = self.api.request("GET", "/health", timeout=5)
        if health.error:
            b.blocked("api_reachable", "GET /api/v1/health -> 200", self._http_summary(health),
                      "The backend API is unreachable, so no acceptance step can be executed.")
        else:
            b.expect("api_reachable", health.status_code == 200,
                     "GET /api/v1/health -> 200", self._http_summary(health))
            if health.status_code == 200:
                b.expect("api_status_up", (health.data or {}).get("status") == "UP",
                         "body.status == 'UP'", health.data)

        ai_health = self.ai.request("GET", "/ai/v1/health", timeout=5)
        if ai_health.error:
            b.blocked("ai_service_reachable", "GET /ai/v1/health -> 200",
                      self._http_summary(ai_health),
                      "The AI service is unreachable, so diagnosis cannot be verified.")
        else:
            b.expect("ai_service_reachable", ai_health.status_code == 200,
                     "GET /ai/v1/health -> 200", self._http_summary(ai_health))
            if ai_health.status_code == 200:
                body = ai_health.data or {}
                b.expect("ai_health_contract",
                         {"status", "service", "model", "ollamaReachable"} <= set(body.keys()),
                         "body has status/service/model/ollamaReachable",
                         sorted(body.keys()))
                b.expect("ollama_reachable", body.get("ollamaReachable") is True,
                         "body.ollamaReachable == true",
                         body.get("ollamaReachable"))
                b.note("ai_model", body.get("model"))

        if self.dry_run:
            b.not_run("operator_authenticated", "would authenticate with ORBIT_USERNAME/ORBIT_PASSWORD")
            return

        self._authenticate(b)

    def _authenticate(self, b: StepBuilder) -> None:
        username = os.environ.get("ORBIT_USERNAME")
        password = os.environ.get("ORBIT_PASSWORD")
        if not username or not password:
            raise PreconditionError(
                "ORBIT_USERNAME and ORBIT_PASSWORD must be set in the environment for --apply. "
                "They are never accepted as command-line arguments."
            )
        self.redact.add(password)

        login = self.api.request("POST", "/auth/login", json_body={"username": username, "password": password})
        if login.status_code != 200:
            raise PreconditionError(f"POST /auth/login failed: {self._http_summary(login)}")

        body = login.data or {}
        token = body.get("token")
        session = body.get("session") or {}
        self.api.set_token(token)
        b.expect("authenticated", bool(token), "login returns a bearer token", "token present" if token else "absent")
        b.expect("credentials_rotated", session.get("mustChangeCredentials") is False,
                 "session.mustChangeCredentials == false",
                 session.get("mustChangeCredentials"))
        if session.get("mustChangeCredentials") is not False:
            raise PreconditionError(
                "The seeded operator must rotate its default credentials before operational "
                "endpoints are reachable (AuthInterceptor returns CREDENTIALS_ROTATION_REQUIRED). "
                "The runner will not rotate credentials; do it once through the ORBIT UI, then rerun."
            )

        projects = self.api.request("GET", "/projects")
        ok = projects.status_code == 200 and bool((projects.data or {}).get("projects"))
        b.expect("projects_listable", ok, "GET /projects -> 200 with at least one project",
                 self._http_summary(projects))
        if ok:
            self.project_id = projects.data["projects"][0]["id"]
            b.note("project_id", self.project_id)

    # -----------------------------------------------------------------------
    # Step 2
    # -----------------------------------------------------------------------
    def step_02_target_setup(self, b: StepBuilder) -> None:
        if not self._require_apply(b, f"would create namespace '{self.namespace}' and bounded RBAC"):
            return

        exists = self.kubectl.run(["get", "namespace", self.namespace], timeout=30)
        if exists.ok:
            raise PreconditionError(f"Namespace '{self.namespace}' already exists; refusing to reuse it.")

        created = self.kubectl.run(["create", "namespace", self.namespace], mutate=True)
        if not created.ok:
            raise PreconditionError(f"Could not create namespace: {created.stderr}")
        self.record_created("namespace", self.namespace)
        b.expect("namespace_created", True, f"namespace {self.namespace} created", "created")

        applied = self.kubectl.run(["apply", "-f", "-"], mutate=True, stdin=self._rbac_manifest())
        if not applied.ok:
            raise PreconditionError(f"Could not apply RBAC: {applied.stderr}")
        for kind, name in (
            ("serviceaccount", "orbit-controller-sa"),
            ("role", "orbit-bounded-operator"),
            ("rolebinding", "orbit-bounded-operator-binding"),
        ):
            self.record_created(kind, name)
        b.expect("rbac_applied", True, "least-privilege Role/RoleBinding applied", "applied")

    def _rbac_manifest(self) -> str:
        return f"""apiVersion: v1
kind: ServiceAccount
metadata:
  name: orbit-controller-sa
  namespace: {self.namespace}
---
apiVersion: rbac.authorization.k8s.io/v1
kind: Role
metadata:
  name: orbit-bounded-operator
  namespace: {self.namespace}
rules:
- apiGroups: ["apps"]
  resources: ["deployments"]
  verbs: ["get", "list", "watch", "patch", "update"]
- apiGroups: ["apps"]
  resources: ["deployments/scale"]
  verbs: ["patch", "update"]
- apiGroups: [""]
  resources: ["pods", "pods/log", "events"]
  verbs: ["get", "list", "watch"]
---
apiVersion: rbac.authorization.k8s.io/v1
kind: RoleBinding
metadata:
  name: orbit-bounded-operator-binding
  namespace: {self.namespace}
subjects:
- kind: ServiceAccount
  name: orbit-controller-sa
  namespace: {self.namespace}
roleRef:
  kind: Role
  name: orbit-bounded-operator
  apiGroup: rbac.authorization.k8s.io
"""

    # -----------------------------------------------------------------------
    # Step 3
    # -----------------------------------------------------------------------
    def step_03_deploy_workload(self, b: StepBuilder) -> None:
        if not self._require_apply(b, f"would deploy {TEST_DEPLOYMENT} ({IMAGE_V1})"):
            return

        applied = self.kubectl.run(["apply", "-f", "-"], mutate=True, stdin=self._workload_manifest(IMAGE_V1))
        if not applied.ok:
            raise PreconditionError(f"Could not apply workload: {applied.stderr}")
        self.record_created("deployment", TEST_DEPLOYMENT)
        self.record_created("service", TEST_DEPLOYMENT)

        rollout = self.kubectl.run(
            ["rollout", "status", f"deployment/{TEST_DEPLOYMENT}", f"--timeout={self.poll_timeout}s"],
            namespace=self.namespace,
        )
        b.expect("rollout_complete", rollout.ok, "deployment rollout succeeds",
                 rollout.stderr or rollout.stdout or "ok")

        pods = self.kubectl.run(
            ["get", "pods", "-l", f"app={TEST_DEPLOYMENT}", "-o", "json"], namespace=self.namespace
        )
        payload = pods.as_json() if pods.ok else None
        items = payload.get("items", []) if isinstance(payload, dict) else []
        ready = 0
        for item in items:
            conditions = item.get("status", {}).get("conditions", [])
            if any(c.get("type") == "Ready" and c.get("status") == "True" for c in conditions):
                ready += 1
        b.expect("two_pods_ready", ready == 2, "2/2 pods Ready", f"{ready}/{len(items)} ready")

    def _workload_manifest(self, image: str) -> str:
        return f"""apiVersion: apps/v1
kind: Deployment
metadata:
  name: {TEST_DEPLOYMENT}
  namespace: {self.namespace}
  labels:
    app: {TEST_DEPLOYMENT}
    orbit.io/managed-by: orbit-gate4-runner
spec:
  replicas: 2
  revisionHistoryLimit: 5
  selector:
    matchLabels:
      app: {TEST_DEPLOYMENT}
  template:
    metadata:
      labels:
        app: {TEST_DEPLOYMENT}
        orbit.io/managed-by: orbit-gate4-runner
    spec:
      containers:
      - name: web
        image: {image}
        imagePullPolicy: IfNotPresent
        ports:
        - name: http
          containerPort: 80
        resources:
          requests:
            cpu: "50m"
            memory: "32Mi"
          limits:
            cpu: "200m"
            memory: "64Mi"
---
apiVersion: v1
kind: Service
metadata:
  name: {TEST_DEPLOYMENT}
  namespace: {self.namespace}
  labels:
    app: {TEST_DEPLOYMENT}
spec:
  type: ClusterIP
  selector:
    app: {TEST_DEPLOYMENT}
  ports:
  - name: http
    port: 80
    targetPort: 80
"""

    # -----------------------------------------------------------------------
    # Step 4
    # -----------------------------------------------------------------------
    def step_04_register_service(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /projects/{id}/services for the test workload"):
            return
        if not self.project_id:
            raise PreconditionError("No project id available (authentication step did not complete).")

        payload = {
            "name": TEST_DEPLOYMENT,
            "namespace": self.namespace,
            "image": IMAGE_V1,
            "replicas": 2,
        }
        created = self.api.request("POST", f"/projects/{self.project_id}/services",
                                   json_body=payload, mutate=True)
        if created.status_code not in (200, 201):
            error = (created.data or {}).get("message") if isinstance(created.data, dict) else created.data
            if created.status_code >= 500 and "orbit-demo" in str(error):
                raise PreconditionError(
                    "The backend refused the disposable namespace: " + str(error)
                )
            b.expect("service_registered", False, "POST /projects/{id}/services -> 200",
                     self._http_summary(created))
            return

        body = created.data or {}
        self.service_id = body.get("id")
        b.expect("service_registered", bool(self.service_id), "response contains service id",
                 self.service_id or body)
        b.expect("service_name_normalised", body.get("name") == TEST_DEPLOYMENT,
                 f"response.name == {TEST_DEPLOYMENT}", body.get("name"))
        b.expect("service_namespace", body.get("namespace") == self.namespace,
                 f"response.namespace == {self.namespace}", body.get("namespace"))

        listing = self.api.request("GET", f"/projects/{self.project_id}/services")
        services = (listing.data or {}).get("services", []) if listing.status_code == 200 else []
        b.expect("service_listed", any(s.get("id") == self.service_id for s in services),
                 "service present in GET /projects/{id}/services",
                 f"{len(services)} services")

    # -----------------------------------------------------------------------
    # Step 5
    # -----------------------------------------------------------------------
    def step_05_live_health(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would poll GET /services/{id} until HEALTHY"):
            return
        if not self.service_id:
            raise PreconditionError("No service id available; registration did not complete.")

        deadline = self.poll_timeout
        details: Optional[Dict[str, Any]] = None
        status_text = ""
        waited = 0
        while waited <= deadline:
            resp = self.api.request("GET", f"/services/{self.service_id}")
            if resp.status_code == 200 and isinstance(resp.data, dict):
                details = resp.data
                status_text = str(details.get("status") or "")
                if status_text == "HEALTHY":
                    break
            _sleep(2)
            waited += 2

        if details is None:
            b.expect("service_detail_readable", False, "GET /services/{id} -> 200", "unavailable")
            return

        b.expect("service_healthy", status_text == "HEALTHY", "status == HEALTHY", status_text)

        health = details.get("health") or {}
        deployment = details.get("deployment") or {}
        ready = health.get("readyReplicas")
        desired = deployment.get("replicas")
        b.expect("replicas_ready", ready == desired and desired == 2,
                 "health.readyReplicas == deployment.replicas == 2",
                 f"{ready}/{desired}")
        b.expect("deployment_image", deployment.get("image") == IMAGE_V1,
                 f"deployment.image == {IMAGE_V1}", deployment.get("image"))
        b.expect("observation_timestamp", parse_iso(health.get("lastScannedAt")) is not None,
                 "health.lastScannedAt parses as a timestamp", health.get("lastScannedAt"))

        # The API does not expose provenance, so the source of this reading is unprovable.
        b.blocked(
            "health_provenance",
            "health reports source=KUBERNETES, stale=false, reason",
            f"available keys: {sorted(health.keys())}",
            "GET /services/{id} exposes only readyReplicas/restartsLastHour/lastScannedAt. "
            "ServiceHealthSnapshot.source/stale/reason has no controller caller "
            "(ClusterRuntime.java:27).",
        )

    # -----------------------------------------------------------------------
    # Step 6
    # -----------------------------------------------------------------------
    def step_06_cause_failure(self, b: StepBuilder) -> None:
        if not self._require_apply(b, f"would set image to {IMAGE_V2}"):
            return

        before = len(self.kubectl.mutations)
        updated = self.kubectl.run(
            ["set", "image", f"deployment/{TEST_DEPLOYMENT}", f"web={IMAGE_V2}"],
            namespace=self.namespace, mutate=True,
        )
        if not updated.ok:
            raise PreconditionError(f"Could not inject failure: {updated.stderr}")
        b.expect("failure_injected", len(self.kubectl.mutations) == before + 1,
                 "exactly one workload mutation", self.kubectl.mutations[before:])

        observed = ""
        waited = 0
        while waited <= self.poll_timeout:
            pods = self.kubectl.run(
                ["get", "pods", "-l", f"app={TEST_DEPLOYMENT}", "-o", "json"], namespace=self.namespace
            )
            payload = pods.as_json() if pods.ok else None
            reasons = set()
            if isinstance(payload, dict):
                for item in payload.get("items", []):
                    for cs in item.get("status", {}).get("containerStatuses", []) or []:
                        waiting = (cs.get("state") or {}).get("waiting") or {}
                        if waiting.get("reason"):
                            reasons.add(waiting["reason"])
            observed = ", ".join(sorted(reasons)) or "no waiting reasons yet"
            if {"ImagePullBackOff", "ErrImagePull"} & reasons:
                break
            _sleep(3)
            waited += 3

        b.expect("image_pull_failure_observed",
                 "ImagePullBackOff" in observed or "ErrImagePull" in observed,
                 "a pod reports ImagePullBackOff/ErrImagePull", observed)

    # -----------------------------------------------------------------------
    # Step 7
    # -----------------------------------------------------------------------
    def step_07_investigate(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /incidents for the failing service"):
            return
        if not self.service_id:
            raise PreconditionError("No service id available; cannot open an incident.")

        created = self.api.request(
            "POST", "/incidents",
            json_body={
                "serviceId": self.service_id,
                "source": "OPERATOR",
                "description": f"{TEST_DEPLOYMENT}: ImagePullBackOff after image update",
            },
            mutate=True,
        )
        body = created.data if isinstance(created.data, dict) else {}
        incident_id = body.get("incidentId")
        b.expect("incident_created", created.status_code == 200 and bool(incident_id),
                 "POST /incidents -> 200 with incidentId", self._http_summary(created))
        if not incident_id:
            return
        b.expect("incident_id_format", bool(INCIDENT_ID_RE.match(str(incident_id))),
                 "incidentId matches INC-###", incident_id)
        b.expect("incident_status_investigating", body.get("status") == "INVESTIGATING",
                 "response.status == INVESTIGATING", body.get("status"))
        self.incident_id = str(incident_id)

        fetched = self.api.request("GET", f"/incidents/{self.incident_id}")
        fetched_body = fetched.data if isinstance(fetched.data, dict) else {}
        b.expect("incident_readable", fetched.status_code == 200,
                 "GET /incidents/{id} -> 200", self._http_summary(fetched))
        b.expect("incident_state", fetched_body.get("status") == "INVESTIGATING",
                 "GET /incidents/{id}.status == INVESTIGATING", fetched_body.get("status"))

    # -----------------------------------------------------------------------
    # Step 8
    # -----------------------------------------------------------------------
    def step_08_collect_evidence(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /incidents/{id}/evidence"):
            return
        if not self.incident_id:
            raise PreconditionError("No incident id available; cannot collect evidence.")

        resp = self.api.request("POST", f"/incidents/{self.incident_id}/evidence", mutate=True)
        if resp.status_code != 200 or not isinstance(resp.data, dict):
            b.expect("evidence_collected", False, "POST /incidents/{id}/evidence -> 200",
                     self._http_summary(resp))
            return

        evidence = resp.data.get("evidence") or {}
        adapter = evidence.get("adapter") or {}
        b.expect("adapter_runtime", adapter.get("runtime") == "KubernetesClusterAdapter",
                 "adapter.runtime == KubernetesClusterAdapter", adapter.get("runtime"))
        b.expect("cluster_reachable", adapter.get("clusterReachable") is True,
                 "adapter.clusterReachable == true", adapter.get("clusterReachable"))

        pods = ((evidence.get("kubernetes") or {}).get("pods") or [])
        b.expect("pods_observed", len(pods) > 0, "at least one pod observation", f"{len(pods)} pods")
        shadow = [p for p in pods if isinstance(p, dict) and p.get("source") == "adapter-shadow-state"]
        b.expect("no_shadow_state", not shadow,
                 "no pod sourced from adapter-shadow-state",
                 f"{len(shadow)} shadow pods" if shadow else "none")

        events = evidence.get("events") or []
        logs = evidence.get("logs") or []
        b.expect("events_or_logs_present", bool(events) or bool(logs),
                 "events or logs collected", f"{len(events)} events, {len(logs)} logs")

        rollout = evidence.get("rolloutHistory") or []
        b.expect("rollout_history_present", len(rollout) > 0,
                 "rollout history collected", f"{len(rollout)} revisions")

        metrics = ((evidence.get("metrics") or {}).get("summary") or [])
        warnings = evidence.get("evidenceWarnings") or []
        b.note("metrics_summary", f"{len(metrics)} samples")
        b.note("evidence_warnings", warnings)
        if not metrics:
            b.note("metrics_unavailable",
                   "no Prometheus samples; recorded as a warning, not a pass")

    # -----------------------------------------------------------------------
    # Step 9
    # -----------------------------------------------------------------------
    def step_09_ask_orbit(self, b: StepBuilder) -> None:
        gap = (
            "The frontend calls GET /api/v1/ai/providers and POST /api/v1/agent/chat "
            "(frontend/src/services/api/httpApi.ts:74,77) but no AgentController exists in "
            "backend/src/main/java/com/orbit/backend/controller/ and the AI service exposes "
            "only /ai/v1/health, /ai/v1/intent and /ai/v1/diagnose. The runner does not "
            "invent the missing contract."
        )

        if self.dry_run:
            b.gap = gap
            b.not_run("agent_chat_contract",
                      "would probe GET /agent/providers and POST /agent/chat")
            return

        if not self.api.authenticated:
            b.gap = gap
            b.not_run("agent_chat_contract", "authentication did not complete")
            return

        probe = self.api.request("GET", "/agent/providers", timeout=10)
        b.blocked(
            "agent_chat_contract",
            "GET /agent/providers and POST /agent/chat exist and return the documented shape",
            self._http_summary(probe),
            gap,
        )

    # -----------------------------------------------------------------------
    # Step 10
    # -----------------------------------------------------------------------
    def step_10_diagnose(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /incidents/{id}/diagnosis"):
            return
        if not self.incident_id:
            raise PreconditionError("No incident id available; cannot request a diagnosis.")

        resp = self.api.request("POST", f"/incidents/{self.incident_id}/diagnosis", mutate=True)
        if resp.status_code != 200 or not isinstance(resp.data, dict):
            b.expect("diagnosis_returned", False, "POST /incidents/{id}/diagnosis -> 200",
                     self._http_summary(resp))
            return

        body = resp.data
        diagnosis = body.get("diagnosis") or {}
        b.expect("diagnosis_present", bool(diagnosis), "response.diagnosis object", sorted(body.keys()))
        category = diagnosis.get("category")
        b.expect("diagnosis_category", isinstance(category, str) and bool(category),
                 "diagnosis.category is a non-empty string", category)

        confidence = diagnosis.get("confidence")
        b.expect("diagnosis_confidence",
                 isinstance(confidence, (int, float)) and 0.0 <= float(confidence) <= 1.0,
                 "diagnosis.confidence in [0,1]", confidence)

        references = diagnosis.get("evidenceReferences") or []
        b.expect("evidence_references", isinstance(references, list) and len(references) > 0,
                 "diagnosis.evidenceReferences is non-empty", references)

        model_used = diagnosis.get("modelUsed")
        b.expect("model_backed",
                 isinstance(model_used, str) and model_used not in ("", "unknown", "fallback-rules"),
                 "diagnosis.modelUsed identifies a model (not fallback-rules)", model_used)

        flags = diagnosis.get("securityFlags") or {}
        b.expect("no_prompt_injection", flags.get("promptInjectionDetected") is False,
                 "securityFlags.promptInjectionDetected == false",
                 flags.get("promptInjectionDetected"))

    # -----------------------------------------------------------------------
    # Step 11
    # -----------------------------------------------------------------------
    def step_11_recommend(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /incidents/{id}/recommendation"):
            return
        if not self.incident_id:
            raise PreconditionError("No incident id available; cannot request a recommendation.")

        resp = self.api.request("POST", f"/incidents/{self.incident_id}/recommendation", mutate=True)
        if resp.status_code != 200 or not isinstance(resp.data, dict):
            b.expect("recommendation_returned", False,
                     "POST /incidents/{id}/recommendation -> 200", self._http_summary(resp))
            return

        body = resp.data
        action_id = body.get("actionId")
        proposal = body.get("action") or {}
        b.expect("action_id_format", bool(ACTION_ID_RE.match(str(action_id or ""))),
                 "actionId matches action-<uuid>", action_id)
        self.action_id = str(action_id) if action_id else None

        action_type = proposal.get("type")
        b.expect("allow_listed_action", action_type in ALLOWED_ACTION_TYPES,
                 f"action.type in {sorted(ALLOWED_ACTION_TYPES)}", action_type)
        b.expect("approval_required", proposal.get("approvalRequired") is True,
                 "action.approvalRequired == true", proposal.get("approvalRequired"))
        b.expect("risk_level", isinstance(proposal.get("riskLevel"), str) and bool(proposal.get("riskLevel")),
                 "action.riskLevel present", proposal.get("riskLevel"))
        b.expect("target_service", proposal.get("targetServiceId") == self.service_id,
                 "action.targetServiceId == registered service id", proposal.get("targetServiceId"))

        if not self.action_id:
            return

        fetched = self.api.request("GET", f"/incidents/{self.incident_id}")
        detail = fetched.data if isinstance(fetched.data, dict) else {}
        action = detail.get("action") or {}
        approval = detail.get("approval") or {}
        b.expect("action_pending_approval", action.get("state") == "PENDING_APPROVAL",
                 "incident.action.state == PENDING_APPROVAL", action.get("state"))
        b.expect("approval_pending_id", bool(APPROVAL_ID_RE.match(str(approval.get("id") or ""))),
                 "incident.approval.id matches app-<uuid>", approval.get("id"))
        b.expect("approval_pending_status", approval.get("status") == "PENDING",
                 "incident.approval.status == PENDING", approval.get("status"))
        if APPROVAL_ID_RE.match(str(approval.get("id") or "")):
            self.approval_id = str(approval["id"])

    # -----------------------------------------------------------------------
    # Step 12
    # -----------------------------------------------------------------------
    def step_12_approve(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /approvals/{app-uuid}/approve"):
            return
        if not (self.approval_id and self.incident_id):
            raise PreconditionError("No approval id available; recommendation step did not complete.")

        resp = self.api.request(
            "POST", f"/approvals/{self.approval_id}/approve",
            json_body={"comment": "Gate 4 acceptance run: approved after reviewing evidence and diagnosis."},
            mutate=True,
        )
        body = resp.data if isinstance(resp.data, dict) else {}
        b.expect("approval_accepted", resp.status_code == 200, "POST /approvals/{id}/approve -> 200",
                 self._http_summary(resp))
        b.expect("approval_status", body.get("status") == "APPROVED",
                 "approval.status == APPROVED", body.get("status"))
        b.expect("approval_decider", bool(body.get("decidedBy")),
                 "approval.decidedBy identifies the operator", body.get("decidedBy"))

        fetched = self.api.request("GET", f"/incidents/{self.incident_id}")
        detail = fetched.data if isinstance(fetched.data, dict) else {}
        b.expect("incident_approved", detail.get("status") == "APPROVED",
                 "incident.status == APPROVED", detail.get("status"))
        b.expect("action_approved", (detail.get("action") or {}).get("state") == "APPROVED",
                 "incident.action.state == APPROVED", (detail.get("action") or {}).get("state"))

    # -----------------------------------------------------------------------
    # Step 13
    # -----------------------------------------------------------------------
    def step_13_execute(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /actions/{action-uuid}/execute"):
            return
        if not (self.action_id and self.incident_id):
            raise PreconditionError("No action id available; recommendation step did not complete.")

        mutations_before = len(self.kubectl.mutations)
        resp = self.api.request("POST", f"/actions/{self.action_id}/execute", mutate=True)
        self.executed_at = utc_now()

        body = resp.data if isinstance(resp.data, dict) else {}
        b.expect("execution_accepted", resp.status_code == 200,
                 "POST /actions/{id}/execute -> 200", self._http_summary(resp))
        b.expect("execution_state", body.get("state") == "EXECUTED",
                 "response.state == EXECUTED", body.get("state"))

        fetched = self.api.request("GET", f"/incidents/{self.incident_id}")
        detail = fetched.data if isinstance(fetched.data, dict) else {}
        b.expect("incident_executed", detail.get("status") == "EXECUTED",
                 "incident.status == EXECUTED", detail.get("status"))

        # Recovery must not have used kubectl: only the injected failure and cleanup may.
        b.expect("no_direct_recovery_mutation", len(self.kubectl.mutations) == mutations_before,
                 "no kubectl mutation during recovery",
                 self.kubectl.mutations[mutations_before:])

    # -----------------------------------------------------------------------
    # Step 14
    # -----------------------------------------------------------------------
    def step_14_verify_and_audit(self, b: StepBuilder) -> None:
        if not self._require_apply(b, "would POST /actions/{id}/verify then GET /incidents/{id}/audit"):
            return
        if not (self.action_id and self.incident_id):
            raise PreconditionError("No action id available; cannot verify recovery.")

        resp = self.api.request(
            "POST", f"/actions/{self.action_id}/verify",
            json_body={"verifyMode": "AUTO"},
            mutate=True,
        )
        if resp.status_code != 200 or not isinstance(resp.data, dict):
            b.expect("verification_returned", False, "POST /actions/{id}/verify -> 200",
                     self._http_summary(resp))
            return

        verification = resp.data
        self.verification = verification
        b.expect("verification_id", bool(VERIFICATION_ID_RE.match(str(verification.get("verificationId") or ""))),
                 "verificationId matches verify-########", verification.get("verificationId"))
        b.expect("verification_action_id", verification.get("actionId") == self.action_id,
                 "actionId echoes the executed action", verification.get("actionId"))
        b.expect("verification_source", verification.get("source") == "KUBERNETES",
                 "source == KUBERNETES", verification.get("source"))
        b.expect("verification_status", verification.get("status") == "SUCCESS",
                 "status == SUCCESS", verification.get("status"))

        observed = parse_iso(verification.get("observedAt"))
        executed = parse_iso(self.executed_at)
        b.expect("verification_fresh",
                 observed is not None and executed is not None and observed >= executed,
                 "observedAt >= local execute timestamp",
                 f"observedAt={verification.get('observedAt')} executedAt={self.executed_at}")

        checks = verification.get("checks") or {}
        b.expect("verification_checks_present",
                 {"kubernetesHealth", "deploymentState", "applicationHealth", "relevantMetrics"} <= set(checks),
                 "checks contain the four runtime observations", sorted(checks.keys()))
        metrics = str(checks.get("relevantMetrics") or "").upper()
        b.expect("verification_not_stale", metrics not in ("STALE", "UNAVAILABLE"),
                 "checks.relevantMetrics is not STALE/UNAVAILABLE", checks.get("relevantMetrics"))

        fetched = self.api.request("GET", f"/incidents/{self.incident_id}")
        detail = fetched.data if isinstance(fetched.data, dict) else {}
        b.expect("incident_resolved", detail.get("status") == "RESOLVED",
                 "incident.status == RESOLVED after successful verification", detail.get("status"))
        b.expect("action_verified", (detail.get("action") or {}).get("state") == "VERIFIED",
                 "incident.action.state == VERIFIED", (detail.get("action") or {}).get("state"))

        audit = self.api.request("GET", f"/incidents/{self.incident_id}/audit")
        if audit.status_code != 200 or not isinstance(audit.data, dict):
            b.expect("audit_retrieved", False, "GET /incidents/{id}/audit -> 200",
                     self._http_summary(audit))
            return

        events = audit.data.get("events") or []
        labels = {e.get("label") for e in events if isinstance(e, dict)}
        missing = [label for label in REQUIRED_AUDIT_LABELS if label not in labels]
        b.expect("audit_retrieved", len(events) > 0, "audit trail has events", f"{len(events)} events")
        b.expect("audit_complete", not missing, "audit contains every required label",
                 f"missing: {missing}" if missing else "all present")

    # -----------------------------------------------------------------------
    # Teardown
    # -----------------------------------------------------------------------
    def teardown(self) -> StepResult:
        b = StepBuilder("teardown", "Cleanup (only resources created by this run)", self.dry_run)
        if self.dry_run:
            b.not_run("cleanup", "would delete only the resources this run created")
            return b.finish("Not executed (dry run); nothing was created")

        if not self.created:
            b.not_run("cleanup", "no resources were created by this run")
            return b.finish("Nothing to clean up")

        # Delete in reverse creation order so the namespace goes last.
        for resource in reversed(self.created):
            kind = resource["kind"]
            name = resource["name"]
            namespace = resource["namespace"] if kind != "namespace" else None
            result = self.kubectl.run(
                ["delete", kind, name, "--ignore-not-found=false"],
                mutate=True, namespace=namespace,
            )
            b.expect(f"delete_{kind}_{name}", result.ok,
                     f"delete {kind}/{name}", result.stderr or "deleted")

        self.created = []
        return b.finish("Deleted resources created by this run")

    # -----------------------------------------------------------------------
    # Orchestration
    # -----------------------------------------------------------------------
    def run(self) -> Dict[str, Any]:
        started_at = utc_now()
        self.log(f"ORBIT Gate 4 acceptance runner — {'APPLY (mutations enabled)' if self.apply else 'DRY RUN'}")
        self.log(f"Source baseline: {SOURCE_BASELINE_COMMIT}")
        self.log(f"Namespace: {self.namespace}   Cluster: kind-{self.cluster}")
        self.log(f"API: {self.api_url}   AI: {self.ai_url}")
        self.log(f"Steps: {TOTAL_STEPS}")

        apply_blockers = [blk for blk in self.contract_blockers if blk.blocks_apply]
        if self.apply and apply_blockers:
            self.halt_reason = (
                "Refusing --apply before any mutation: "
                + "; ".join(f"{blk.id}: {blk.summary}" for blk in apply_blockers)
            )

        for spec in PLAN:
            if self.halt_reason and spec.index > 1:
                b = StepBuilder(spec.step_id, spec.title, self.dry_run)
                b.not_run("step", f"not attempted: {self.halt_reason}")
                self.steps.append(b.finish("Not attempted; a blocker stopped the run"))
                continue

            self.log_step(spec)
            b = StepBuilder(spec.step_id, spec.title, self.dry_run)
            try:
                getattr(self, spec.method)(b)
            except PreconditionError as exc:
                b.blocked("precondition", "step preconditions satisfied", str(exc), gap=str(exc))
            except DryRunViolation:
                raise
            except SafetyViolation:
                raise
            except Exception as exc:  # noqa: BLE001 - report, never mask
                b.expect("unexpected_error", False, "step completes without an exception",
                         f"{type(exc).__name__}: {exc}")

            result = b.finish(spec.summary)
            self.steps.append(result)
            self._print_step(result)

            if result.status == Status.FAIL and self.apply:
                self.halt_reason = f"step '{spec.step_id}' failed"
                self.log(f"Halting: {self.halt_reason}")

        teardown = self.teardown()
        self._print_step(teardown)

        return self._build_report(started_at, teardown)

    def _build_report(self, started_at: str, teardown: StepResult) -> Dict[str, Any]:
        overall = self._overall_status(teardown)
        counts = {status: 0 for status in (Status.PASS, Status.FAIL, Status.BLOCKED, Status.NOT_RUN)}
        for step in self.steps:
            counts[step.status] = counts.get(step.status, 0) + 1

        return {
            "runner": "orbit-gate4-acceptance",
            "source_baseline_commit": SOURCE_BASELINE_COMMIT,
            "started_at": started_at,
            "completed_at": utc_now(),
            "mode": "APPLY" if self.apply else "DRY_RUN",
            "dry_run": self.dry_run,
            "overall_status": overall,
            "exit_code": self.exit_code(overall),
            "total_steps": TOTAL_STEPS,
            "verified_steps": counts[Status.PASS],
            "failed_steps": counts[Status.FAIL],
            "blocked_steps": counts[Status.BLOCKED],
            "not_run_steps": counts[Status.NOT_RUN],
            "namespace": self.namespace,
            "kind_cluster": self.cluster,
            "steps": [self._step_to_dict(s) for s in self.steps],
            "teardown": self._step_to_dict(teardown),
            "created_resources": list(self.created),
            "mutations": list(self.mutations),
            "contract_blockers": [self._blocker_to_dict(blk) for blk in self.contract_blockers],
            "halt_reason": self.halt_reason,
            "live_behavior_verified": overall == Overall.VERIFIED,
        }

    def _overall_status(self, teardown: StepResult) -> str:
        if teardown.status == Status.FAIL:
            return Overall.FAILED
        statuses = [s.status for s in self.steps]
        if Status.FAIL in statuses:
            return Overall.FAILED
        if Status.BLOCKED in statuses or self.halt_reason:
            return Overall.BLOCKED
        if self.dry_run:
            return Overall.INCOMPLETE
        if all(s == Status.PASS for s in statuses) and len(statuses) == TOTAL_STEPS:
            return Overall.VERIFIED
        return Overall.INCOMPLETE

    @staticmethod
    def exit_code(overall: str) -> int:
        return {
            Overall.VERIFIED: EXIT_VERIFIED,
            Overall.FAILED: EXIT_FAILED,
            Overall.INCOMPLETE: EXIT_INCOMPLETE,
            Overall.BLOCKED: EXIT_BLOCKED,
            Overall.SAFETY_VIOLATION: EXIT_SAFETY_VIOLATION,
        }.get(overall, EXIT_FAILED)

    def _step_to_dict(self, step: StepResult) -> Dict[str, Any]:
        return {
            "step_id": step.step_id,
            "title": step.title,
            "status": step.status,
            "summary": self.redact(step.summary),
            "gap": self.redact(step.gap) if step.gap else None,
            "started_at": step.started_at,
            "finished_at": step.finished_at,
            "checks": [
                {
                    "name": c.name,
                    "status": c.status,
                    "expected": self.redact(c.expected),
                    "observed": self.redact(c.observed),
                }
                for c in step.checks
            ],
        }

    @staticmethod
    def _blocker_to_dict(blocker: ContractBlocker) -> Dict[str, Any]:
        return {
            "id": blocker.id,
            "summary": blocker.summary,
            "evidence": blocker.evidence,
            "consequence": blocker.consequence,
            "blocks_apply": blocker.blocks_apply,
        }

    def _print_step(self, step: StepResult) -> None:
        self.log(f"[{step.status}] {step.step_id}: {step.summary}")
        for check in step.checks:
            if check.status != Status.PASS:
                self.log(f"    - {check.status} {check.name}: expected {check.expected}; observed {check.observed}")

    @staticmethod
    def _http_summary(resp: HttpResponse) -> str:
        if resp.error:
            return f"transport error: {resp.error}"
        body = resp.data
        if isinstance(body, dict):
            if body.get("code") or body.get("message"):
                return f"HTTP {resp.status_code} {body.get('code', '')} {body.get('message', '')}".strip()
            keys = sorted(body.keys())
            return f"HTTP {resp.status_code} keys={keys}"
        return f"HTTP {resp.status_code}"


def _sleep(seconds: float) -> None:
    import time
    time.sleep(seconds)


# =============================================================================
# Entry point
# =============================================================================

def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="ORBIT Gate 4 end-to-end acceptance runner (dry run by default).",
    )
    parser.add_argument("--apply", action="store_true",
                        help="Enable real mutations and cleanup (default: dry run, no mutation at all).")
    parser.add_argument("--namespace",
                        help=f"Disposable namespace matching {NAMESPACE_RE.pattern} (default: generated).")
    parser.add_argument("--cluster", default=DEFAULT_KIND_CLUSTER,
                        help=f"Kind cluster name (default: {DEFAULT_KIND_CLUSTER}).")
    parser.add_argument("--api-url", default=DEFAULT_API_URL, help=f"Backend base URL (default: {DEFAULT_API_URL}).")
    parser.add_argument("--ai-url", default=DEFAULT_AI_URL, help=f"AI service base URL (default: {DEFAULT_AI_URL}).")
    parser.add_argument("--poll-timeout", type=int, default=120,
                        help="Seconds to wait for a condition before giving up (default: 120).")
    parser.add_argument("--output", type=Path, default=None,
                        help="Result JSON path (default: scripts/e2e/results/gate4-acceptance-<ts>.json).")
    parser.add_argument("-v", "--verbose", action="store_true", help="Verbose output.")
    return parser


def default_output_path() -> Path:
    stamp = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
    return Path(__file__).resolve().parent / "results" / f"gate4-acceptance-{stamp}.json"


def main(argv: Optional[Sequence[str]] = None) -> int:
    args = build_parser().parse_args(argv)

    try:
        runner = Gate4Runner(
            apply=args.apply,
            namespace=args.namespace,
            verbose=args.verbose,
            cluster=args.cluster,
            api_url=args.api_url,
            ai_url=args.ai_url,
            poll_timeout=args.poll_timeout,
            output_path=args.output or default_output_path(),
        )
    except SafetyViolation as exc:
        print(f"[SAFETY] {exc}", file=sys.stderr)
        print("Exit 4: safety violation. No cluster or API call was made.", file=sys.stderr)
        return EXIT_SAFETY_VIOLATION

    try:
        report = runner.run()
    except SafetyViolation as exc:
        print(f"[SAFETY] {exc}", file=sys.stderr)
        return EXIT_SAFETY_VIOLATION
    except DryRunViolation as exc:
        print(f"[BUG] {exc}", file=sys.stderr)
        return EXIT_FAILED

    output = Path(runner.output_path)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2), encoding="utf-8")

    counts = (
        f"{report['verified_steps']}/{report['total_steps']} steps verified "
        f"({report['failed_steps']} failed, {report['blocked_steps']} blocked, "
        f"{report['not_run_steps']} not run)"
    )
    print("\n" + "=" * 68)
    print(f"GATE 4 ACCEPTANCE: {report['overall_status']}")
    print("=" * 68)
    print(f"Mode:      {report['mode']}")
    print(f"Steps:     {counts}")
    print(f"Namespace: {report['namespace']}   Cluster: kind-{report['kind_cluster']}")
    print(f"Result:    {output}")
    if report["contract_blockers"]:
        print("Contract blockers:")
        for blocker in report["contract_blockers"]:
            print(f"  - {blocker['id']}: {blocker['summary']}")
    if report["halt_reason"]:
        print(f"Halt:      {report['halt_reason']}")
    if report["overall_status"] != Overall.VERIFIED:
        print("This run does not prove Gate 4 acceptance.")
    print("=" * 68)
    return int(report["exit_code"])


if __name__ == "__main__":
    sys.exit(main())
