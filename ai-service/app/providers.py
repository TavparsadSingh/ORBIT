"""Provider abstraction for ORBIT AI Service.

Supports per-request provider selection between:
  - ollama: Local Ollama instance via langchain-ollama
  - openai: Any OpenAI-compatible API via langchain-openai

API keys are server-side only; never returned in API responses.
"""

import logging
from typing import Any, Dict, List, Optional, Tuple

import httpx
from pydantic import BaseModel

from app.config import (
    OLLAMA_BASE_URL, OLLAMA_MODEL, OLLAMA_ENABLED, OLLAMA_TIMEOUT_SECONDS,
    OPENAI_BASE_URL, OPENAI_API_KEY, OPENAI_MODEL, OPENAI_TIMEOUT_SECONDS,
    OPENAI_ENABLED, DEFAULT_PROVIDER,
)

logger = logging.getLogger("orbit.ai.providers")


class ProviderInfo(BaseModel):
    """Public provider metadata (never includes secrets)."""
    id: str
    displayName: str
    model: str
    enabled: bool
    isDefault: bool


def list_providers() -> List[ProviderInfo]:
    """Return configured providers with their public metadata. Never returns secrets."""
    providers = []
    if OLLAMA_ENABLED:
        providers.append(ProviderInfo(
            id="ollama",
            displayName="Local Ollama",
            model=OLLAMA_MODEL,
            enabled=True,
            isDefault=(DEFAULT_PROVIDER == "ollama"),
        ))
    if OPENAI_ENABLED:
        providers.append(ProviderInfo(
            id="openai",
            displayName="OpenAI-Compatible API",
            model=OPENAI_MODEL,
            enabled=True,
            isDefault=(DEFAULT_PROVIDER == "openai"),
        ))
    return providers


def get_default_provider_id() -> Optional[str]:
    """Return the default provider ID, or the first available one."""
    providers = list_providers()
    for p in providers:
        if p.isDefault:
            return p.id
    if providers:
        return providers[0].id
    return None


def resolve_provider_id(requested: Optional[str]) -> str:
    """Resolve a requested provider ID to a valid configured one, or fail."""
    providers = {p.id: p for p in list_providers()}
    if not providers:
        raise ProviderUnavailableError("No AI providers are configured.")

    if requested and requested in providers:
        return requested

    if requested and requested not in providers:
        raise ProviderUnavailableError(
            f"Provider '{requested}' is not configured. "
            f"Available: {list(providers.keys())}"
        )

    # Fall back to default
    default_id = get_default_provider_id()
    if default_id:
        return default_id
    raise ProviderUnavailableError("No default AI provider is configured.")


class ProviderUnavailableError(Exception):
    """Raised when a requested provider is not available."""
    pass


# --- Ollama health probe ---

def check_ollama_status(timeout_seconds: float = 2.0) -> Tuple[bool, bool]:
    """Check if Ollama server is running and if the configured model is loaded.

    Returns:
        (is_reachable, model_available)
    """
    if not OLLAMA_ENABLED:
        return False, False

    try:
        url = f"{OLLAMA_BASE_URL}/api/tags"
        resp = httpx.get(url, timeout=timeout_seconds)
        if resp.status_code == 200:
            data = resp.json()
            models = [m.get("name", "").split(":")[0] for m in data.get("models", [])]
            full_models = [m.get("name", "") for m in data.get("models", [])]
            target = OLLAMA_MODEL.split(":")[0]
            model_available = OLLAMA_MODEL in full_models or target in models
            return True, model_available
    except Exception as e:
        logger.debug(f"Ollama reachability probe failed: {e}")
        return False, False

    return False, False


# --- LLM instantiation ---

def get_chat_llm(provider_id: str, timeout: Optional[float] = None):
    """Return a LangChain chat model for the given provider.

    Raises ProviderUnavailableError if the provider is misconfigured or unreachable.
    """
    if provider_id == "ollama":
        return _get_ollama_llm(timeout)
    elif provider_id == "openai":
        return _get_openai_llm(timeout)
    else:
        raise ProviderUnavailableError(f"Unknown provider: {provider_id}")


def get_provider_model_name(provider_id: str) -> str:
    """Return the model name string for a provider."""
    if provider_id == "ollama":
        return f"ollama/{OLLAMA_MODEL}"
    elif provider_id == "openai":
        return f"openai/{OPENAI_MODEL}"
    return f"{provider_id}/unknown"


def _get_ollama_llm(timeout: Optional[float] = None):
    """Instantiate ChatOllama with configured parameters."""
    from langchain_ollama import ChatOllama

    timeout_val = timeout or OLLAMA_TIMEOUT_SECONDS
    return ChatOllama(
        model=OLLAMA_MODEL,
        base_url=OLLAMA_BASE_URL,
        temperature=0.0,
        num_ctx=4096,
        client_kwargs={"timeout": timeout_val},
    )


def _get_openai_llm(timeout: Optional[float] = None):
    """Instantiate ChatOpenAI pointing to the configured OpenAI-compatible API."""
    if not OPENAI_ENABLED:
        raise ProviderUnavailableError(
            "OpenAI-compatible provider is not configured. "
            "Set OPENAI_BASE_URL and OPENAI_API_KEY."
        )

    from langchain_openai import ChatOpenAI

    timeout_val = timeout or OPENAI_TIMEOUT_SECONDS
    return ChatOpenAI(
        model=OPENAI_MODEL,
        base_url=OPENAI_BASE_URL,
        api_key=OPENAI_API_KEY,
        temperature=0.0,
        request_timeout=timeout_val,
    )
