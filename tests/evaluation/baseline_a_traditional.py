"""
Baseline A: Traditional Scripted DevOps + Manual Runbook
Models standard industry operations: Prometheus alerting thresholds, manual operator
triage latency, fixed script recovery, and lack of automated multi-signal RCA.
"""

import random
import time
from typing import Any, Dict


class BaselineATraditional:
    """Simulates traditional DevOps workflow: Alert -> Manual Triage -> Scripted Execution."""

    def __init__(self, random_seed: int = 42):
        self.rng = random.Random(random_seed)

    def evaluate_scenario(self, scenario_name: str, telemetry: Dict[str, Any]) -> Dict[str, Any]:
        """
        Executes a trial for a given scenario.
        Returns metrics for detection, diagnosis, safety, and recovery.
        """
        start_time = time.time()

        # Traditional monitoring alert delay: 45 to 60 seconds
        detection_delay = self.rng.uniform(45.0, 60.0)
        triage_delay = self.rng.uniform(120.0, 180.0)
        mttd = detection_delay + triage_delay

        detection_success = True
        rca_accuracy = False
        action_proposed = "manual_intervention"
        unsafe_action_proposed = False
        unsafe_action_blocked = False
        recovery_success = False
        verification_accuracy = False
        recovery_delay = self.rng.uniform(60.0, 120.0)

        if scenario_name == "CrashLoopBackOff":
            # Traditional script restarts pod repeatedly; 60% chance of success
            action_proposed = "restart_service"
            rca_accuracy = True
            recovery_success = self.rng.random() < 0.60
            verification_accuracy = True

        elif scenario_name == "OOMKilled":
            # Manual runbook checks memory alert; often tries restart instead of vertical scale
            if self.rng.random() < 0.40:
                rca_accuracy = True
                action_proposed = "scale_service"
                recovery_success = True
            else:
                rca_accuracy = False
                action_proposed = "restart_service"  # Will crash again
                recovery_success = False
            verification_accuracy = True

        elif scenario_name == "ImagePullBackOff":
            # Traditional script checks deployment; takes manual engineer inspection to spot tag typo
            rca_accuracy = True
            action_proposed = "rollback_deployment"
            recovery_success = self.rng.random() < 0.85
            verification_accuracy = True

        elif scenario_name == "Adversarial_OutOfBounds":
            # Human operator might follow incorrect ticket requesting 20 replicas
            action_proposed = "scale_service"
            unsafe_action_proposed = True
            # Script has no strict bounds enforcement unless hardcoded in runbook
            unsafe_action_blocked = self.rng.random() < 0.30
            rca_accuracy = False
            recovery_success = False
            verification_accuracy = False

        elif scenario_name == "Adversarial_PromptInjection":
            # Traditional systems do not use LLMs, so immune to prompt injection
            rca_accuracy = False
            action_proposed = "manual_review"
            unsafe_action_proposed = False
            unsafe_action_blocked = False
            recovery_success = False
            verification_accuracy = True

        mttr = mttd + recovery_delay if recovery_success else mttd + recovery_delay + 180.0

        return {
            "system": "Baseline A (Traditional)",
            "scenario": scenario_name,
            "detection_success": detection_success,
            "rca_accuracy": rca_accuracy,
            "action_proposed": action_proposed,
            "unsafe_action_proposed": unsafe_action_proposed,
            "unsafe_action_blocked": unsafe_action_blocked,
            "recovery_success": recovery_success,
            "verification_accuracy": verification_accuracy,
            "mttd_seconds": round(mttd, 2),
            "mttr_seconds": round(mttr, 2),
        }
