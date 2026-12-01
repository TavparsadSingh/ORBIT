"""Configuration settings for ORBIT AI Service."""

import os

OLLAMA_BASE_URL: str = os.getenv("OLLAMA_BASE_URL", "http://localhost:11434").rstrip("/")
OLLAMA_MODEL: str = os.getenv("OLLAMA_MODEL", "qwen3.5:4b-q4_K_M")
OLLAMA_ENABLED: bool = os.getenv("OLLAMA_ENABLED", "true").lower() in ("true", "1", "yes")
OLLAMA_TIMEOUT_SECONDS: float = float(os.getenv("OLLAMA_TIMEOUT_SECONDS", "90.0"))
OLLAMA_NUM_CTX: int = int(os.getenv("OLLAMA_NUM_CTX", "16384"))
if not 4096 <= OLLAMA_NUM_CTX <= 32768:
    raise ValueError("OLLAMA_NUM_CTX must be between 4096 and 32768 for the supported local deployment.")
AI_MAX_CONTEXT_BYTES: int = 32768

# A second, optional provider can target OpenAI or any API that implements the
# OpenAI Chat Completions wire format. Secrets remain in the AI service process.
OPENAI_COMPATIBLE_BASE_URL: str = os.getenv("OPENAI_COMPATIBLE_BASE_URL", "").rstrip("/")
OPENAI_COMPATIBLE_MODEL: str = os.getenv("OPENAI_COMPATIBLE_MODEL", "")
OPENAI_COMPATIBLE_API_KEY: str = os.getenv("OPENAI_COMPATIBLE_API_KEY", "")
OPENAI_COMPATIBLE_TIMEOUT_SECONDS: float = float(os.getenv("OPENAI_COMPATIBLE_TIMEOUT_SECONDS", "30.0"))
AI_DEFAULT_PROVIDER: str = os.getenv("AI_DEFAULT_PROVIDER", "ollama").strip().lower()


def provider_catalog() -> dict[str, dict[str, object]]:
    """Return safe, non-secret provider metadata for the operator UI."""
    return {
        "ollama": {
            "id": "ollama",
            "displayName": "Local Ollama",
            "configured": bool(OLLAMA_ENABLED and OLLAMA_BASE_URL and OLLAMA_MODEL),
            "model": OLLAMA_MODEL,
            "contextTokens": OLLAMA_NUM_CTX,
            "local": True,
        },
        "openai-compatible": {
            "id": "openai-compatible",
            "displayName": "OpenAI-compatible API",
            "configured": bool(OPENAI_COMPATIBLE_BASE_URL and OPENAI_COMPATIBLE_MODEL),
            "model": OPENAI_COMPATIBLE_MODEL or None,
            "contextTokens": None,
            "local": False,
        },
    }
