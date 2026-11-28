"""Focused, hermetic tests for the Gate 4 acceptance runner.

No network, no cluster and no credentials are used. The backend contract exercised here
was read from source at gate4_acceptance.SOURCE_BASELINE_COMMIT.
"""

from __future__ import annotations

import json
import sys
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import gate4_acceptance as g4  # noqa: E402


NAMESPACE = "orbit-gate4-abc12345"
ACTION_ID = "action-11111111-2222-3333-4444-555555555555"
APPROVAL_ID = "app-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
SERVICE_ID = "svc-1"
PROJECT_ID = "proj-1"
PASSWORD = "s3cr3t-password"
TOKEN = "tok-SECRET-VALUE"


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


# -----------------------------------------------------------------------------
# Fakes
# -----------------------------------------------------------------------------

class FakeResponse:
    def __init__(self, status_code: int, payload=None, text: str = "") -> None:
        self.status_code = status_code
        self._payload = payload
        self.text = text or json.dumps(payload)

    def json(self):
        if self._payload is None:
            raise ValueError("no json")
        return self._payload


class FakeSession:
    def __init__(self, handler) -> None:
        self.handler = handler
        self.calls = []

    def request(self, method, url, json=None, params=None, headers=None, timeout=None):
        self.calls.append({"method": method, "url": url, "body": json, "headers": headers or {}})
        return self.handler(method, url, json)


class FakeKubectl:
    """Mimics the real Kubectl interface including the dry-run guard."""

    def __init__(self, runner, handler=None) -> None:
        self.runner = runner
        self.handler = handler or (lambda args, namespace: g4.CmdResult(0, "", ""))
        self.calls = []
        self.mutations = []

    def run(self, args, *, mutate=False, stdin=None, timeout=None, namespace=None):
        if mutate:
            self.runner._guard("kubectl " + " ".join(args[:3]))
        self.calls.append({"args": list(args), "namespace": namespace, "mutate": mutate})
        if mutate:
            self.mutations.append(" ".join(args[:3]))
        return self.handler(list(args), namespace)


def make_runner(*, apply: bool, session=None, namespace: str = NAMESPACE) -> g4.Gate4Runner:
    runner = g4.Gate4Runner(
        apply=apply,
        namespace=namespace,
        verbose=False,
        cluster="orbit-cluster",
        api_url="http://api.test/api/v1",
        ai_url="http://ai.test",
        poll_timeout=1,
        output_path=Path("unused.json"),
        api_session=session,
    )
    return runner


def ok_handler(payload, status=200):
    return lambda method, url, body: FakeResponse(status, payload)


def run_quiet(runner):
    """Run the runner with its console log captured so test output stays readable."""
    import contextlib
    import io
    with contextlib.redirect_stdout(io.StringIO()):
        return runner.run()


# -----------------------------------------------------------------------------
# Namespace safety
# -----------------------------------------------------------------------------

class NamespaceSafetyTests(unittest.TestCase):
    def test_rejects_protected_namespaces(self):
        for name in ("orbit-demo", "default", "kube-system", "kube-public", "kube-node-lease"):
            with self.subTest(name=name):
                with self.assertRaises(g4.SafetyViolation):
                    g4.validate_namespace(name)

    def test_rejects_names_outside_the_disposable_prefix(self):
        for name in ("production", "orbit-gate4", "gate4-abc", "orbit-gate4-BAD", "orbit-demo-2"):
            with self.subTest(name=name):
                with self.assertRaises(g4.SafetyViolation):
                    g4.validate_namespace(name)

    def test_rejects_empty_and_whitespace(self):
        for name in ("", "   "):
            with self.subTest(name=name):
                with self.assertRaises(g4.SafetyViolation):
                    g4.validate_namespace(name)

    def test_accepts_generated_and_valid_supplied_names(self):
        generated = g4.generate_namespace()
        self.assertEqual(g4.validate_namespace(generated), generated)
        self.assertEqual(g4.validate_namespace("orbit-gate4-test"), "orbit-gate4-test")

    def test_runner_construction_refuses_orbit_demo(self):
        with self.assertRaises(g4.SafetyViolation):
            make_runner(apply=False, namespace="orbit-demo")

    def test_main_exits_four_without_any_call(self):
        code = g4.main(["--namespace", "orbit-demo"])
        self.assertEqual(code, g4.EXIT_SAFETY_VIOLATION)

    def test_invalid_cluster_name_is_rejected(self):
        with self.assertRaises(g4.SafetyViolation):
            g4.validate_cluster_name("Bad Cluster;rm -rf")


# -----------------------------------------------------------------------------
# Step accounting (the 14-vs-20 discrepancy)
# -----------------------------------------------------------------------------

class StepAccountingTests(unittest.TestCase):
    def test_plan_has_fourteen_unique_steps(self):
        self.assertEqual(g4.TOTAL_STEPS, 14)
        ids = [s.step_id for s in g4.PLAN]
        self.assertEqual(len(ids), 14)
        self.assertEqual(len(set(ids)), 14)
        self.assertEqual([s.index for s in g4.PLAN], list(range(1, 15)))

    def test_step_status_derivation(self):
        b = g4.StepBuilder("s", "t", dry_run=False)
        b.expect("a", True, "x", "y")
        b.expect("b", True, "x", "y")
        self.assertEqual(b.status(), g4.Status.PASS)

        b = g4.StepBuilder("s", "t", dry_run=False)
        b.expect("a", True, "x", "y")
        b.expect("b", False, "x", "y")
        self.assertEqual(b.status(), g4.Status.FAIL)

        b = g4.StepBuilder("s", "t", dry_run=False)
        b.expect("a", True, "x", "y")
        b.blocked("b", "x", "y", "gap")
        self.assertEqual(b.status(), g4.Status.BLOCKED)

        b = g4.StepBuilder("s", "t", dry_run=True)
        b.not_run("a", "x")
        self.assertEqual(b.status(), g4.Status.NOT_RUN)

        # One executed check plus one skipped check is not a pass.
        b = g4.StepBuilder("s", "t", dry_run=False)
        b.expect("a", True, "x", "y")
        b.not_run("b", "x")
        self.assertEqual(b.status(), g4.Status.NOT_RUN)

    def test_blocked_and_failed_beats_partial(self):
        b = g4.StepBuilder("s", "t", dry_run=False)
        b.blocked("a", "x", "y", "gap")
        b.not_run("b", "x")
        self.assertEqual(b.status(), g4.Status.BLOCKED)

        b = g4.StepBuilder("s", "t", dry_run=False)
        b.blocked("a", "x", "y", "gap")
        b.expect("b", False, "x", "y")
        self.assertEqual(b.status(), g4.Status.FAIL)

    def test_empty_step_is_not_run(self):
        self.assertEqual(g4.StepBuilder("s", "t", False).status(), g4.Status.NOT_RUN)


# -----------------------------------------------------------------------------
# Dry run performs no mutation
# -----------------------------------------------------------------------------

def dry_run_handler(method, url, body):
    if url.endswith("/ai/v1/health"):
        return FakeResponse(200, {"status": "UP", "service": "orbit-ai-service",
                                  "version": "0.1.0", "model": "qwen", "ollamaReachable": True})
    if url.endswith("/health"):
        return FakeResponse(200, {"status": "UP"})
    return FakeResponse(200, {})


def base_kubectl_handler(args, namespace):
    """Read-only kubectl answers a healthy cluster would give."""
    if args[:2] == ["get", "nodes"]:
        return g4.CmdResult(0, "node/orbit-control-plane", "")
    if args[:2] == ["version", "--client"]:
        return g4.CmdResult(0, json.dumps({"clientVersion": {"gitVersion": "v1.30.0"}}), "")
    if args[:2] == ["get", "namespace"]:
        return g4.CmdResult(1, "", "Error from server (NotFound)")
    return g4.CmdResult(0, "", "")


class DryRunTests(unittest.TestCase):
    def _run(self, handler):
        session = FakeSession(handler)
        runner = make_runner(apply=False, session=session)
        runner.kubectl = FakeKubectl(runner, base_kubectl_handler)
        with mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"), \
                mock.patch.object(g4, "_sleep", lambda _s: None):
            report = run_quiet(runner)
        return runner, session, report

    def test_dry_run_emits_one_row_per_step(self):
        _, _, report = self._run(dry_run_handler)
        self.assertEqual(len(report["steps"]), 14)
        self.assertEqual(report["total_steps"], 14)
        total = (report["verified_steps"] + report["failed_steps"]
                 + report["blocked_steps"] + report["not_run_steps"])
        self.assertEqual(total, 14)

    def test_dry_run_never_posts_or_mutates(self):
        runner, session, report = self._run(dry_run_handler)
        self.assertEqual([c for c in session.calls if c["method"] != "GET"], [])
        self.assertEqual(runner.kubectl.mutations, [])
        self.assertEqual(report["mutations"], [])
        self.assertEqual(report["created_resources"], [])

    def test_dry_run_does_not_claim_verification(self):
        _, _, report = self._run(dry_run_handler)
        self.assertFalse(report["live_behavior_verified"])
        self.assertNotEqual(report["overall_status"], g4.Overall.VERIFIED)
        self.assertNotEqual(report["exit_code"], 0)

    def test_dry_run_requires_no_credentials(self):
        with mock.patch.dict("os.environ", {}, clear=True):
            _, session, _ = self._run(dry_run_handler)
        self.assertTrue(all("/auth/login" not in c["url"] for c in session.calls))

    def test_dry_run_teardown_does_nothing(self):
        runner, _, report = self._run(dry_run_handler)
        self.assertEqual(report["teardown"]["status"], g4.Status.NOT_RUN)
        self.assertEqual(runner.kubectl.mutations, [])

    def test_real_kubectl_guard_blocks_mutation_in_dry_run(self):
        runner = make_runner(apply=False)
        with self.assertRaises(g4.DryRunViolation):
            runner.kubectl.run(["delete", "namespace", NAMESPACE], mutate=True)
        self.assertEqual(runner.kubectl.mutations, [])


# -----------------------------------------------------------------------------
# Unreachable services are reported accurately
# -----------------------------------------------------------------------------

class UnreachableServiceTests(unittest.TestCase):
    def test_unreachable_services_report_blocked_and_exit_nonzero(self):
        def handler(method, url, body):
            raise ConnectionError("connection refused")

        runner = make_runner(apply=False, session=FakeSession(handler))
        runner.kubectl = FakeKubectl(runner, base_kubectl_handler)
        with mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"):
            report = run_quiet(runner)

        self.assertEqual(report["overall_status"], g4.Overall.BLOCKED)
        self.assertEqual(report["exit_code"], g4.EXIT_BLOCKED)
        self.assertNotEqual(report["exit_code"], 0)

        prereq = next(s for s in report["steps"] if s["step_id"] == "prerequisites")
        self.assertEqual(prereq["status"], g4.Status.BLOCKED)
        checks = {c["name"]: c for c in prereq["checks"]}
        self.assertEqual(checks["api_reachable"]["status"], g4.Status.BLOCKED)
        self.assertIn("transport error", checks["api_reachable"]["observed"])
        self.assertEqual(checks["ai_service_reachable"]["status"], g4.Status.BLOCKED)
        self.assertNotIn("UP", checks["api_reachable"]["observed"])

        # Nothing was attempted beyond the read-only prerequisite step.
        self.assertEqual(report["mutations"], [])

    def test_missing_kubectl_blocks_instead_of_passing(self):
        runner = make_runner(apply=False, session=FakeSession(dry_run_handler))
        runner.kubectl = FakeKubectl(runner)
        with mock.patch.object(g4.shutil, "which", return_value=None):
            report = run_quiet(runner)
        prereq = next(s for s in report["steps"] if s["step_id"] == "prerequisites")
        self.assertEqual(prereq["status"], g4.Status.BLOCKED)
        self.assertNotEqual(report["exit_code"], 0)


# -----------------------------------------------------------------------------
# Apply mode: fail closed, cleanup scoping
# -----------------------------------------------------------------------------

class ApplyGuardTests(unittest.TestCase):
    def test_apply_is_refused_before_any_mutation(self):
        session = FakeSession(dry_run_handler)
        runner = make_runner(apply=True, session=session)
        runner.kubectl = FakeKubectl(runner, base_kubectl_handler)
        with mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"):
            report = run_quiet(runner)

        self.assertEqual(report["overall_status"], g4.Overall.BLOCKED)
        self.assertEqual(report["exit_code"], g4.EXIT_BLOCKED)
        self.assertEqual(report["mutations"], [])
        self.assertEqual(runner.kubectl.mutations, [])
        self.assertIn("namespace-policy", report["halt_reason"])
        self.assertFalse(report["live_behavior_verified"])
        # Only the read-only prerequisite step was attempted.
        attempted = [s for s in report["steps"] if s["status"] != g4.Status.NOT_RUN]
        self.assertEqual([s["step_id"] for s in attempted], ["prerequisites"])

    def test_cleanup_deletes_only_created_resources_namespace_last(self):
        runner = make_runner(apply=True)
        runner.kubectl = FakeKubectl(runner)
        for kind, name in (
            ("namespace", NAMESPACE),
            ("serviceaccount", "orbit-controller-sa"),
            ("role", "orbit-bounded-operator"),
            ("rolebinding", "orbit-bounded-operator-binding"),
            ("deployment", g4.TEST_DEPLOYMENT),
            ("service", g4.TEST_DEPLOYMENT),
        ):
            runner.record_created(kind, name)

        result = runner.teardown()

        self.assertEqual(result.status, g4.Status.PASS)
        deletes = [c for c in runner.kubectl.calls if c["args"][:1] == ["delete"]]
        self.assertEqual(len(deletes), 6)
        self.assertEqual([c["args"][1] for c in deletes][-1], "namespace")
        for call in deletes:
            kind, name = call["args"][1], call["args"][2]
            if kind == "namespace":
                self.assertEqual(name, NAMESPACE)
                self.assertIsNone(call["namespace"])
            else:
                self.assertEqual(call["namespace"], NAMESPACE)

    def test_cleanup_never_deletes_the_protected_namespace(self):
        runner = make_runner(apply=True)
        runner.kubectl = FakeKubectl(runner)
        runner.record_created("namespace", NAMESPACE)
        runner.teardown()
        deleted = [c["args"][2] for c in runner.kubectl.calls if c["args"][0] == "delete"]
        self.assertNotIn("orbit-demo", deleted)
        self.assertEqual(deleted, [NAMESPACE])

    def test_cleanup_with_nothing_created_is_not_run(self):
        runner = make_runner(apply=True)
        runner.kubectl = FakeKubectl(runner)
        result = runner.teardown()
        self.assertEqual(result.status, g4.Status.NOT_RUN)
        self.assertEqual(runner.kubectl.calls, [])

    def test_cleanup_failure_fails_the_run(self):
        runner = make_runner(apply=True)
        runner.kubectl = FakeKubectl(runner, lambda args, ns: g4.CmdResult(1, "", "boom"))
        runner.record_created("namespace", NAMESPACE)
        result = runner.teardown()
        self.assertEqual(result.status, g4.Status.FAIL)


# -----------------------------------------------------------------------------
# API contract regression tests
# -----------------------------------------------------------------------------

class ContractTests(unittest.TestCase):
    def test_source_blockers_are_recorded(self):
        ids = {b.id for b in g4.SOURCE_CONTRACT_BLOCKERS}
        self.assertEqual(ids, {"namespace-policy", "service-health-provenance", "agent-chat-endpoints"})
        self.assertTrue(next(b for b in g4.SOURCE_CONTRACT_BLOCKERS if b.id == "namespace-policy").blocks_apply)

    def test_ai_health_uses_ollamaReachable_not_providerReachable(self):
        session = FakeSession(lambda m, u, b: FakeResponse(
            200, {"status": "UP", "service": "orbit-ai-service", "version": "0.1.0",
                  "model": "qwen", "providerReachable": True}))
        runner = make_runner(apply=False, session=session)
        runner.kubectl = FakeKubectl(runner, lambda a, n: g4.CmdResult(0, "node/a", ""))
        b = g4.StepBuilder("prerequisites", "p", dry_run=True)
        with mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"):
            runner.step_01_prerequisites(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["ai_health_contract"].status, g4.Status.FAIL)
        self.assertEqual(checks["ollama_reachable"].status, g4.Status.FAIL)

    def test_recommendation_requires_action_type_field(self):
        """The old runner read `proposal.actionType`; the API sends `action.type`."""
        wrong = {"actionId": ACTION_ID, "proposal": {"actionType": "ROLLBACK"}}
        session = FakeSession(lambda m, u, b: FakeResponse(200, wrong))
        runner = make_runner(apply=True, session=session)
        runner.incident_id = "INC-001"
        runner.service_id = SERVICE_ID
        b = g4.StepBuilder("recommend", "r", dry_run=False)
        runner.step_11_recommend(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["allow_listed_action"].status, g4.Status.FAIL)
        self.assertEqual(b.status(), g4.Status.FAIL)

    def test_recommendation_accepts_the_real_contract(self):
        good = {
            "actionId": ACTION_ID,
            "action": {"type": "ROLLBACK", "targetServiceId": SERVICE_ID,
                       "riskLevel": "MEDIUM", "approvalRequired": True, "reason": "r"},
        }
        incident = {"status": "PENDING_APPROVAL",
                    "action": {"id": ACTION_ID, "state": "PENDING_APPROVAL"},
                    "approval": {"id": APPROVAL_ID, "status": "PENDING"}}

        def handler(method, url, body):
            if url.endswith("/recommendation"):
                return FakeResponse(200, good)
            return FakeResponse(200, incident)

        runner = make_runner(apply=True, session=FakeSession(handler))
        runner.incident_id = "INC-001"
        runner.service_id = SERVICE_ID
        b = g4.StepBuilder("recommend", "r", dry_run=False)
        runner.step_11_recommend(b)
        self.assertEqual(b.status(), g4.Status.PASS, [c.__dict__ for c in b.checks])
        self.assertEqual(runner.approval_id, APPROVAL_ID)

    def test_approval_keeps_the_app_prefix(self):
        session = FakeSession(lambda m, u, b: FakeResponse(200, {"status": "APPROVED", "decidedBy": "operator"}))
        runner = make_runner(apply=True, session=session)
        runner.approval_id = APPROVAL_ID
        runner.incident_id = "INC-001"
        b = g4.StepBuilder("approve", "a", dry_run=False)
        runner.step_12_approve(b)
        self.assertEqual(session.calls[0]["url"], f"http://api.test/api/v1/approvals/{APPROVAL_ID}/approve")
        self.assertNotIn("/approvals/aaaa", session.calls[0]["url"])

    def test_execute_keeps_the_action_prefix(self):
        session = FakeSession(lambda m, u, b: FakeResponse(200, {"state": "EXECUTED"}))
        runner = make_runner(apply=True, session=session)
        runner.action_id = ACTION_ID
        runner.incident_id = "INC-001"
        b = g4.StepBuilder("execute", "e", dry_run=False)
        runner.step_13_execute(b)
        self.assertEqual(session.calls[0]["url"],
                         f"http://api.test/api/v1/actions/{ACTION_ID}/execute")
        self.assertEqual(b.status(), g4.Status.FAIL)  # incident snapshot missing -> honest failure

    def test_verify_sends_verifyMode_and_reads_flat_response(self):
        verification = {
            "verificationId": "verify-1234abcd",
            "status": "SUCCESS",
            "checks": {"kubernetesHealth": "HEALTHY", "deploymentState": "AVAILABLE",
                       "applicationHealth": "HEALTHY", "relevantMetrics": "STABLE"},
            "source": "KUBERNETES",
            "observedAt": now_iso(),
            "actionId": ACTION_ID,
        }
        audit = {"events": [{"label": label} for label in g4.REQUIRED_AUDIT_LABELS]}

        def handler(method, url, body):
            if url.endswith("/verify"):
                return FakeResponse(200, verification)
            if url.endswith("/audit"):
                return FakeResponse(200, audit)
            return FakeResponse(200, {"status": "RESOLVED",
                                      "action": {"id": ACTION_ID, "state": "VERIFIED"}})

        runner = make_runner(apply=True, session=FakeSession(handler))
        runner.action_id = ACTION_ID
        runner.incident_id = "INC-001"
        runner.executed_at = "2000-01-01T00:00:00Z"
        b = g4.StepBuilder("verify", "v", dry_run=False)
        runner.step_14_verify_and_audit(b)
        self.assertEqual(session_body(runner), {"verifyMode": "AUTO"})
        self.assertEqual(b.status(), g4.Status.PASS, [c.__dict__ for c in b.checks])

    def test_verify_rejects_a_wrapped_response(self):
        """The old runner read response['verification']; the API returns a flat object."""
        wrapped = {"verification": {"status": "SUCCESS", "source": "KUBERNETES"}}
        session = FakeSession(lambda m, u, b: FakeResponse(200, wrapped))
        runner = make_runner(apply=True, session=session)
        runner.action_id = ACTION_ID
        runner.incident_id = "INC-001"
        runner.executed_at = now_iso()
        b = g4.StepBuilder("verify", "v", dry_run=False)
        runner.step_14_verify_and_audit(b)
        self.assertEqual(b.status(), g4.Status.FAIL)

    def test_verify_rejects_inconclusive_recovery(self):
        verification = {
            "verificationId": "verify-1234abcd", "status": "INCONCLUSIVE",
            "checks": {"kubernetesHealth": "UNKNOWN", "deploymentState": "UNKNOWN",
                       "applicationHealth": "UNKNOWN", "relevantMetrics": "STALE"},
            "source": "KUBERNETES", "observedAt": now_iso(), "actionId": ACTION_ID,
        }
        session = FakeSession(lambda m, u, b: FakeResponse(200, verification))
        runner = make_runner(apply=True, session=session)
        runner.action_id = ACTION_ID
        runner.incident_id = "INC-001"
        runner.executed_at = "2000-01-01T00:00:00Z"
        b = g4.StepBuilder("verify", "v", dry_run=False)
        runner.step_14_verify_and_audit(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["verification_status"].status, g4.Status.FAIL)
        self.assertEqual(checks["verification_not_stale"].status, g4.Status.FAIL)

    def test_evidence_rejects_shadow_state(self):
        evidence = {
            "incidentId": "INC-001",
            "evidence": {
                "adapter": {"runtime": "KubernetesClusterAdapter", "clusterReachable": True},
                "kubernetes": {"pods": [{"name": "p", "source": "adapter-shadow-state"}]},
                "events": [{"reason": "x"}], "logs": [], "rolloutHistory": [{"revision": 1}],
                "metrics": {"summary": []},
            },
        }
        session = FakeSession(lambda m, u, b: FakeResponse(200, evidence))
        runner = make_runner(apply=True, session=session)
        runner.incident_id = "INC-001"
        b = g4.StepBuilder("evidence", "e", dry_run=False)
        runner.step_08_collect_evidence(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["no_shadow_state"].status, g4.Status.FAIL)

    def test_evidence_requires_live_cluster(self):
        evidence = {"evidence": {"adapter": {"runtime": "KubernetesClusterAdapter", "clusterReachable": False},
                                 "kubernetes": {"pods": []}, "events": [], "logs": [],
                                 "rolloutHistory": []}}
        session = FakeSession(lambda m, u, b: FakeResponse(200, evidence))
        runner = make_runner(apply=True, session=session)
        runner.incident_id = "INC-001"
        b = g4.StepBuilder("evidence", "e", dry_run=False)
        runner.step_08_collect_evidence(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["cluster_reachable"].status, g4.Status.FAIL)
        self.assertEqual(checks["pods_observed"].status, g4.Status.FAIL)

    def test_live_health_provenance_is_blocked_not_passed(self):
        detail = {"status": "HEALTHY",
                  "health": {"readyReplicas": 2, "restartsLastHour": 0, "lastScannedAt": now_iso()},
                  "deployment": {"image": g4.IMAGE_V1, "replicas": 2}}
        session = FakeSession(lambda m, u, b: FakeResponse(200, detail))
        runner = make_runner(apply=True, session=session)
        runner.service_id = SERVICE_ID
        b = g4.StepBuilder("health", "h", dry_run=False)
        runner.step_05_live_health(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["service_healthy"].status, g4.Status.PASS)
        self.assertEqual(checks["health_provenance"].status, g4.Status.BLOCKED)
        self.assertEqual(b.status(), g4.Status.BLOCKED)

    def test_ask_orbit_is_always_blocked(self):
        session = FakeSession(lambda m, u, b: FakeResponse(404, {"code": "NOT_FOUND"}))
        runner = make_runner(apply=True, session=session)
        runner.api.set_token(TOKEN)
        b = g4.StepBuilder("ask", "a", dry_run=False)
        runner.step_09_ask_orbit(b)
        self.assertEqual(b.status(), g4.Status.BLOCKED)

    def test_ask_orbit_is_not_run_in_a_dry_run(self):
        session = FakeSession(dry_run_handler)
        runner = make_runner(apply=False, session=session)
        b = g4.StepBuilder("ask", "a", dry_run=True)
        runner.step_09_ask_orbit(b)
        self.assertEqual(b.status(), g4.Status.NOT_RUN)
        self.assertIsNotNone(b.gap)
        self.assertEqual([c for c in session.calls if "agent" in c["url"]], [])

    def test_diagnosis_rejects_fallback_model(self):
        payload = {"diagnosis": {"category": "IMAGE_PULL_BACKOFF", "confidence": 0.9,
                                 "evidenceReferences": ["kubernetes.pods"],
                                 "modelUsed": "fallback-rules",
                                 "securityFlags": {"promptInjectionDetected": False}}}
        session = FakeSession(lambda m, u, b: FakeResponse(200, payload))
        runner = make_runner(apply=True, session=session)
        runner.incident_id = "INC-001"
        b = g4.StepBuilder("diagnose", "d", dry_run=False)
        runner.step_10_diagnose(b)
        checks = {c.name: c for c in b.checks}
        self.assertEqual(checks["model_backed"].status, g4.Status.FAIL)


def session_body(runner) -> dict:
    for call in runner.api._session.calls:
        if call["url"].endswith("/verify"):
            return call["body"]
    return {}


# -----------------------------------------------------------------------------
# Full happy path: accounting + secret hygiene
# -----------------------------------------------------------------------------

class FullHappyPathTests(unittest.TestCase):
    def _handler(self, state):
        def handler(method, url, body):
            if url.endswith("/auth/login"):
                return FakeResponse(200, {"user": {"id": "u1", "username": "operator", "role": "OPERATOR"},
                                          "session": {"authenticated": True, "mustChangeCredentials": False},
                                          "token": TOKEN})
            if url.endswith("/ai/v1/health"):
                return FakeResponse(200, {"status": "UP", "service": "orbit-ai-service",
                                          "version": "0.1.0", "model": "qwen", "ollamaReachable": True})
            if url.endswith("/health"):
                return FakeResponse(200, {"status": "UP"})
            if url.endswith("/projects"):
                return FakeResponse(200, {"projects": [{"id": PROJECT_ID, "name": "P"}]})
            if url.endswith(f"/projects/{PROJECT_ID}/services") and method == "POST":
                return FakeResponse(200, {"id": SERVICE_ID, "name": g4.TEST_DEPLOYMENT,
                                          "namespace": NAMESPACE, "status": "HEALTHY"})
            if url.endswith(f"/projects/{PROJECT_ID}/services"):
                return FakeResponse(200, {"services": [{"id": SERVICE_ID, "name": g4.TEST_DEPLOYMENT}]})
            if url.endswith(f"/services/{SERVICE_ID}"):
                return FakeResponse(200, {
                    "status": "HEALTHY",
                    "health": {"readyReplicas": 2, "restartsLastHour": 0, "lastScannedAt": now_iso()},
                    "deployment": {"image": g4.IMAGE_V1, "replicas": 2, "revision": 2},
                })
            if url.endswith("/incidents") and method == "POST":
                return FakeResponse(200, {"incidentId": "INC-001", "status": "INVESTIGATING"})
            if url.endswith("/evidence"):
                return FakeResponse(200, {"incidentId": "INC-001", "evidence": {
                    "adapter": {"runtime": "KubernetesClusterAdapter", "clusterReachable": True},
                    "kubernetes": {"pods": [{"name": "p1"}, {"name": "p2"}]},
                    "events": [{"reason": "Failed"}], "logs": [{"pod": "p1"}],
                    "rolloutHistory": [{"revision": 1}], "metrics": {"summary": [{"v": 1}]},
                }})
            if url.endswith("/diagnosis"):
                return FakeResponse(200, {"diagnosis": {
                    "category": "IMAGE_PULL_BACKOFF", "confidence": 0.93,
                    "evidenceReferences": ["kubernetes.pods"],
                    "modelUsed": "ollama/qwen2.5-coder:7b",
                    "securityFlags": {"promptInjectionDetected": False}}})
            if url.endswith("/recommendation"):
                state["incident"] = {
                    "status": "PENDING_APPROVAL",
                    "action": {"id": ACTION_ID, "state": "PENDING_APPROVAL"},
                    "approval": {"id": APPROVAL_ID, "status": "PENDING"},
                }
                return FakeResponse(200, {"actionId": ACTION_ID, "action": {
                    "type": "ROLLBACK", "targetServiceId": SERVICE_ID, "riskLevel": "MEDIUM",
                    "approvalRequired": True, "reason": "r"}})
            if url.endswith("/approve"):
                state["incident"] = {
                    "status": "APPROVED",
                    "action": {"id": ACTION_ID, "state": "APPROVED"},
                    "approval": {"id": APPROVAL_ID, "status": "APPROVED"},
                }
                return FakeResponse(200, {"id": APPROVAL_ID, "status": "APPROVED", "decidedBy": "operator"})
            if url.endswith("/execute"):
                state["incident"] = {
                    "status": "EXECUTED",
                    "action": {"id": ACTION_ID, "state": "EXECUTED"},
                    "approval": {"id": APPROVAL_ID, "status": "APPROVED"},
                }
                return FakeResponse(200, {"id": ACTION_ID, "state": "EXECUTED"})
            if url.endswith("/verify"):
                state["incident"] = {
                    "status": "RESOLVED",
                    "action": {"id": ACTION_ID, "state": "VERIFIED"},
                    "approval": {"id": APPROVAL_ID, "status": "APPROVED"},
                }
                return FakeResponse(200, {
                    "verificationId": "verify-1234abcd", "status": "SUCCESS",
                    "checks": {"kubernetesHealth": "HEALTHY", "deploymentState": "AVAILABLE",
                               "applicationHealth": "HEALTHY", "relevantMetrics": "STABLE"},
                    "source": "KUBERNETES", "observedAt": now_iso(), "actionId": ACTION_ID})
            if url.endswith("/audit"):
                return FakeResponse(200, {"events": [{"label": l} for l in g4.REQUIRED_AUDIT_LABELS]})
            if "/incidents/INC-001" in url:
                return FakeResponse(200, state.get("incident", {"status": "INVESTIGATING"}))
            return FakeResponse(404, {"code": "NOT_FOUND"})
        return handler

    def _kubectl(self, state):
        def handler(args, namespace):
            if args[:2] == ["get", "nodes"]:
                return g4.CmdResult(0, "node/orbit-control-plane", "")
            if args[:2] == ["version", "--client"]:
                return g4.CmdResult(0, json.dumps({"clientVersion": {"gitVersion": "v1.30.0"}}), "")
            if args[:2] == ["get", "namespace"]:
                return g4.CmdResult(1, "", "NotFound")
            if args[:2] == ["set", "image"]:
                state["failed"] = True
                return g4.CmdResult(0, "deployment updated", "")
            if args[:2] == ["get", "pods"]:
                if state.get("failed"):
                    pod = {"status": {"conditions": [], "containerStatuses": [
                        {"state": {"waiting": {"reason": "ImagePullBackOff"}}}]}}
                    return g4.CmdResult(0, json.dumps({"items": [pod]}), "")
                pod = {"status": {"conditions": [{"type": "Ready", "status": "True"}],
                                  "containerStatuses": [{"state": {"running": {}}}]}}
                return g4.CmdResult(0, json.dumps({"items": [pod, pod]}), "")
            return g4.CmdResult(0, "", "")
        return handler

    def test_full_apply_run_is_honest_about_the_two_contract_gaps(self):
        state: dict = {}
        session = FakeSession(self._handler(state))
        runner = make_runner(apply=True, session=session)
        runner.contract_blockers = []  # simulate a backend that permits disposable namespaces
        runner.kubectl = FakeKubectl(runner, self._kubectl(state))

        with mock.patch.dict("os.environ", {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": PASSWORD}, clear=False), \
                mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"), \
                mock.patch.object(g4, "_sleep", lambda _s: None):
            report = run_quiet(runner)

        self.assertEqual(len(report["steps"]), 14)
        statuses = {s["step_id"]: s["status"] for s in report["steps"]}
        self.assertEqual(statuses["live_health"], g4.Status.BLOCKED)
        self.assertEqual(statuses["ask_orbit"], g4.Status.BLOCKED)
        other = {k: v for k, v in statuses.items() if k not in ("live_health", "ask_orbit")}
        self.assertEqual({v for v in other.values()}, {g4.Status.PASS}, other)
        self.assertEqual(report["verified_steps"], 12)
        self.assertEqual(report["blocked_steps"], 2)
        self.assertEqual(report["overall_status"], g4.Overall.BLOCKED)
        self.assertEqual(report["exit_code"], g4.EXIT_BLOCKED)
        self.assertFalse(report["live_behavior_verified"])

    def test_report_never_contains_credentials_or_tokens(self):
        state: dict = {}
        session = FakeSession(self._handler(state))
        runner = make_runner(apply=True, session=session)
        runner.contract_blockers = []
        runner.kubectl = FakeKubectl(runner, self._kubectl(state))

        with mock.patch.dict("os.environ", {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": PASSWORD}, clear=False), \
                mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"), \
                mock.patch.object(g4, "_sleep", lambda _s: None):
            report = run_quiet(runner)

        serialised = json.dumps(report)
        self.assertNotIn(PASSWORD, serialised)
        self.assertNotIn(TOKEN, serialised)
        self.assertNotIn("Bearer", serialised)

    def test_redactor_masks_registered_secrets(self):
        redactor = g4.Redactor()
        redactor.add(TOKEN)
        self.assertEqual(redactor(f"Authorization: Bearer {TOKEN}"), "Authorization: Bearer ***REDACTED***")
        self.assertEqual(redactor.scrub({"a": [TOKEN]}), {"a": ["***REDACTED***"]})

    def test_failed_step_stops_apply_and_exits_nonzero(self):
        state: dict = {}

        def handler(method, url, body):
            if url.endswith("/diagnosis"):
                return FakeResponse(200, {"diagnosis": {"category": "", "confidence": 5,
                                                        "evidenceReferences": [],
                                                        "modelUsed": "fallback-rules",
                                                        "securityFlags": {"promptInjectionDetected": True}}})
            return self._handler(state)(method, url, body)

        session = FakeSession(handler)
        runner = make_runner(apply=True, session=session)
        runner.contract_blockers = []
        runner.kubectl = FakeKubectl(runner, self._kubectl(state))

        with mock.patch.dict("os.environ", {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": PASSWORD}, clear=False), \
                mock.patch.object(g4.shutil, "which", return_value="/usr/bin/kubectl"), \
                mock.patch.object(g4, "_sleep", lambda _s: None):
            report = run_quiet(runner)

        self.assertEqual(report["overall_status"], g4.Overall.FAILED)
        self.assertEqual(report["exit_code"], g4.EXIT_FAILED)
        self.assertFalse(report["live_behavior_verified"])
        # Steps 1-4 and 6-8 pass; 5 and 9 are blocked; 10 fails; 11-14 are not run.
        self.assertEqual(report["verified_steps"], 7)


if __name__ == "__main__":
    unittest.main(verbosity=2)
