import io
import json
import unittest
import urllib.error
from unittest.mock import Mock, patch

from system_c_orbit import SystemCOrbit


class FakeResponse:
    def __init__(self, body, status=200):
        self.body = json.dumps(body).encode("utf-8") if not isinstance(body, bytes) else body
        self.status = status

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False

    def read(self):
        return self.body

    def getcode(self):
        return self.status


class SequenceOpener:
    def __init__(self, responses):
        self.responses = list(responses)
        self.requests = []

    def open(self, request, timeout=None):
        self.requests.append(request)
        response = self.responses.pop(0)
        if isinstance(response, Exception):
            raise response
        return response


def healthy_live_responses():
    return [
        FakeResponse({"user": {"username": "operator"}}),
        FakeResponse({"projects": [{"id": "project-1"}]}),
        FakeResponse({"services": [{"id": "svc-1", "name": "orders-service"}]}),
        FakeResponse({"incidentId": "INC-001", "status": "INVESTIGATING"}),
        FakeResponse({"diagnosis": {
            "category": "CrashLoopBackOff",
            "summary": "Repeated container failures",
            "evidenceReferences": ["kubernetes.pods"],
        }}),
        FakeResponse({"actionId": "action-1", "action": {"type": "ROLLBACK"}}),
    ]


class SystemCOrbitLiveModeTests(unittest.TestCase):
    def test_standalone_mode_keeps_deterministic_fallback_explicit(self):
        system = SystemCOrbit(mode="standalone")
        system._evaluate_standalone = Mock(return_value={"execution_mode": "standalone"})

        result = system.evaluate_scenario("CrashLoopBackOff", {})

        self.assertEqual("standalone", result["execution_mode"])
        system._evaluate_standalone.assert_called_once()

    def test_live_failure_does_not_fall_back_to_standalone(self):
        system = SystemCOrbit(mode="live")
        system._evaluate_live = Mock(side_effect=RuntimeError("live service unavailable"))
        system._evaluate_standalone = Mock()

        with self.assertRaisesRegex(RuntimeError, "live service unavailable"):
            system.evaluate_scenario("CrashLoopBackOff", {})

        system._evaluate_standalone.assert_not_called()

    def test_live_probe_never_requests_approval_execution_or_verification(self):
        opener = SequenceOpener(healthy_live_responses())
        with patch("system_c_orbit.urllib.request.build_opener", return_value=opener), patch.dict(
            "os.environ",
            {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": "test-secret"},
        ):
            result = SystemCOrbit(mode="live", backend_url="http://backend.test").evaluate_scenario(
                "CrashLoopBackOff", {"serviceName": "orders-service", "logs": "crashed"}
            )

        paths = [request.full_url for request in opener.requests]
        self.assertEqual(6, len(paths))
        self.assertTrue(any(path.endswith("/recommendation") for path in paths))
        self.assertFalse(any(path.endswith("/approve") for path in paths))
        self.assertFalse(any(path.endswith("/execute") for path in paths))
        self.assertFalse(any(path.endswith("/verify") for path in paths))
        self.assertEqual("ROLLBACK", result["action_proposed"])
        self.assertEqual("NOT_REQUESTED", result["action_execution"])
        self.assertEqual("NOT_REQUESTED", result["verification"])
        self.assertIsNone(result["recovery_success"])
        self.assertIsNone(result["verification_accuracy"])

    def test_live_recommendation_http_failure_is_a_trial_error(self):
        opener = SequenceOpener(healthy_live_responses()[:-1] + [
            urllib.error.HTTPError(
                "http://backend.test/api/v1/incidents/INC-001/recommendation",
                503,
                "Unavailable",
                {},
                io.BytesIO(b"service unavailable"),
            )
        ])
        with patch("system_c_orbit.urllib.request.build_opener", return_value=opener), patch.dict(
            "os.environ",
            {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": "test-secret"},
        ):
            with self.assertRaisesRegex(RuntimeError, "recommendation failed"):
                SystemCOrbit(mode="live", backend_url="http://backend.test").evaluate_scenario(
                    "CrashLoopBackOff", {"serviceName": "orders-service"}
                )

    def test_live_mode_requires_credentials_from_environment(self):
        with patch.dict("os.environ", {}, clear=True):
            with self.assertRaisesRegex(RuntimeError, "ORBIT_USERNAME and ORBIT_PASSWORD"):
                SystemCOrbit(mode="live", backend_url="http://backend.test").evaluate_scenario(
                    "CrashLoopBackOff", {"serviceName": "orders-service"}
                )

    def test_live_required_stages_propagate_http_failures(self):
        stages = ["login", "project lookup", "service lookup", "incident creation", "diagnosis"]
        for stage_index, stage_name in enumerate(stages):
            with self.subTest(stage=stage_name):
                failure = urllib.error.HTTPError(
                    "http://backend.test/failed-stage",
                    503,
                    "Unavailable",
                    {},
                    io.BytesIO(b"unavailable"),
                )
                opener = SequenceOpener(healthy_live_responses()[:stage_index] + [failure])
                with patch("system_c_orbit.urllib.request.build_opener", return_value=opener), patch.dict(
                    "os.environ",
                    {"ORBIT_USERNAME": "operator", "ORBIT_PASSWORD": "test-secret"},
                ):
                    with self.assertRaisesRegex(RuntimeError, stage_name):
                        SystemCOrbit(mode="live", backend_url="http://backend.test").evaluate_scenario(
                            "CrashLoopBackOff", {"serviceName": "orders-service"}
                        )

    def test_live_invalid_json_and_missing_incident_id_are_errors(self):
        invalid_diagnosis = healthy_live_responses()
        invalid_diagnosis[4] = FakeResponse(b"not-json")
        missing_incident = healthy_live_responses()
        missing_incident[3] = FakeResponse({"status": "INVESTIGATING"})

        for responses, message in [
            (invalid_diagnosis, "diagnosis returned invalid JSON"),
            (missing_incident, "no incident identifier"),
        ]:
            opener = SequenceOpener(responses)
            with self.subTest(message=message), patch(
                "system_c_orbit.urllib.request.build_opener", return_value=opener
            ), patch.dict("os.environ", {
                "ORBIT_USERNAME": "operator",
                "ORBIT_PASSWORD": "test-secret",
            }):
                with self.assertRaisesRegex(RuntimeError, message):
                    SystemCOrbit(mode="live", backend_url="http://backend.test").evaluate_scenario(
                        "CrashLoopBackOff", {"serviceName": "orders-service"}
                    )


if __name__ == "__main__":
    unittest.main()
