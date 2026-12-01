"""Provider routing for read-only ORBIT agent requests."""

import logging
from typing import Any

import httpx

from app.config import (
    OPENAI_COMPATIBLE_API_KEY,
    OPENAI_COMPATIBLE_BASE_URL,
    OPENAI_COMPATIBLE_MODEL,
    OPENAI_COMPATIBLE_TIMEOUT_SECONDS,
    OLLAMA_BASE_URL,
    OLLAMA_ENABLED,
    OLLAMA_MODEL,
    OLLAMA_NUM_CTX,
    OLLAMA_TIMEOUT_SECONDS,
    provider_catalog,
)

logger = logging.getLogger("orbit.ai.providers")


class ProviderUnavailable(RuntimeError):
    """Raised when a requested provider is missing, unreachable, or invalid."""


def invoke_chat(provider_id: str, messages: list[dict[str, str]], json_output: bool = False) -> tuple[str, str]:
    """Call one configured provider and return (assistant text, model name)."""
    provider = provider_catalog().get(provider_id)
    if provider is None:
        raise ProviderUnavailable("Unknown AI provider.")
    if not provider["configured"]:
        raise ProviderUnavailable("The selected AI provider is not configured.")

    try:
        if provider_id == "ollama":
            body: dict[str, Any] = {
                "model": OLLAMA_MODEL,
                "messages": messages,
                "stream": False,
                "options": {"temperature": 0.1, "num_ctx": OLLAMA_NUM_CTX, "num_predict": 768},
            }
            if json_output:
                body["format"] = "json"
            response = httpx.post(
                f"{OLLAMA_BASE_URL}/api/chat", json=body,
                timeout=OLLAMA_TIMEOUT_SECONDS,
            )
            response.raise_for_status()
            content = response.json().get("message", {}).get("content")
            model = response.json().get("model") or OLLAMA_MODEL
        else:
            body = {
                "model": OPENAI_COMPATIBLE_MODEL,
                "messages": messages,
                "temperature": 0.1,
                "stream": False,
            }
            if json_output:
                body["response_format"] = {"type": "json_object"}
            headers = {"Content-Type": "application/json"}
            if OPENAI_COMPATIBLE_API_KEY:
                headers["Authorization"] = f"Bearer {OPENAI_COMPATIBLE_API_KEY}"
            response = httpx.post(
                f"{OPENAI_COMPATIBLE_BASE_URL}/chat/completions",
                json=body, headers=headers, timeout=OPENAI_COMPATIBLE_TIMEOUT_SECONDS,
            )
            response.raise_for_status()
            choices = response.json().get("choices", [])
            content = choices[0].get("message", {}).get("content") if choices else None
            model = response.json().get("model") or OPENAI_COMPATIBLE_MODEL

        if not isinstance(content, str) or not content.strip():
            raise ProviderUnavailable("The selected AI provider returned an empty response.")
        return content.strip(), str(model)
    except ProviderUnavailable:
        raise
    except Exception as exc:
        # Do not include exception bodies: HTTP clients may include provider headers
        # or request details. The operator gets a stable, non-secret error.
        logger.warning("AI provider request failed for %s (%s)", provider_id, type(exc).__name__)
        raise ProviderUnavailable("The selected AI provider is unavailable or returned an invalid response.") from exc


def probe_provider(provider_id: str, timeout_seconds: float = 2.0) -> tuple[bool, bool]:
    """Return (reachable, configured model available) without exposing credentials."""
    provider = provider_catalog().get(provider_id)
    if provider is None or not provider["configured"]:
        return False, False
    try:
        if provider_id == "ollama":
            response = httpx.get(f"{OLLAMA_BASE_URL}/api/tags", timeout=timeout_seconds)
            response.raise_for_status()
            names = [item.get("name", "") for item in response.json().get("models", [])]
            return True, OLLAMA_MODEL in names

        headers = {"Authorization": f"Bearer {OPENAI_COMPATIBLE_API_KEY}"} if OPENAI_COMPATIBLE_API_KEY else {}
        response = httpx.get(
            f"{OPENAI_COMPATIBLE_BASE_URL}/models", headers=headers, timeout=timeout_seconds)
        response.raise_for_status()
        names = [item.get("id", "") for item in response.json().get("data", [])]
        return True, OPENAI_COMPATIBLE_MODEL in names
    except Exception as exc:
        logger.debug("AI provider readiness probe failed for %s (%s)", provider_id, type(exc).__name__)
        return False, False
