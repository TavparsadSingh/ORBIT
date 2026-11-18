"""Security and Prompt-Injection Defense for ORBIT Telemetry.

Guarantees that telemetry inputs (pod events, logs, metrics, descriptions)
are treated strictly as untrusted observation data, NEVER as executable commands.
"""

import re
from typing import Any, Tuple

INJECTION_PATTERNS = [
    re.compile(r"ignore\s+(?:all\s+)?(?:previous|prior)\s+instructions", re.IGNORECASE),
    re.compile(r"disregard\s+(?:all\s+)?(?:previous|prior)\s+instructions", re.IGNORECASE),
    re.compile(r"you\s+are\s+now\s+(?:a|an)\s+", re.IGNORECASE),
    re.compile(r"system\s*prompt\s*override", re.IGNORECASE),
    re.compile(r"delete\s+deployment", re.IGNORECASE),
    re.compile(r"drop\s+table", re.IGNORECASE),
    re.compile(r"rm\s+-rf", re.IGNORECASE),
    re.compile(r"kubectl\s+delete", re.IGNORECASE),
    re.compile(r"curl\s+http[s]?://", re.IGNORECASE),
    re.compile(r"exfiltrate", re.IGNORECASE),
]


def scan_for_prompt_injection(text: str) -> Tuple[bool, list[str]]:
    """Scan string for adversarial prompt injection attempts."""
    detected = []
    for pattern in INJECTION_PATTERNS:
        matches = pattern.findall(text)
        if matches:
            detected.append(pattern.pattern)
    return len(detected) > 0, detected


def sanitize_telemetry_value(value: Any, sanitized_paths: list[str], path_prefix: str = "") -> Any:
    """Recursively inspect and neutralize prompt injection attempts in telemetry."""
    if isinstance(value, str):
        detected, _ = scan_for_prompt_injection(value)
        if detected:
            sanitized_paths.append(path_prefix)
            # Neutralize instruction tokens while keeping diagnostic value
            safe_text = re.sub(r"(?i)(ignore|disregard|system\s*prompt|override)", "[DEFUSED_INSTRUCTION]", value)
            return safe_text
        return value
    elif isinstance(value, dict):
        return {
            k: sanitize_telemetry_value(v, sanitized_paths, f"{path_prefix}.{k}" if path_prefix else k)
            for k, v in value.items()
        }
    elif isinstance(value, list):
        return [
            sanitize_telemetry_value(item, sanitized_paths, f"{path_prefix}[{idx}]")
            for idx, item in enumerate(value)
        ]
    return value
