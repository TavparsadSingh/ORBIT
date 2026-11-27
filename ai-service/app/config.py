"""Configuration settings for ORBIT AI Service.

Supports two provider backends:
  - ollama: Local Ollama instance (default)
  - openai: Any OpenAI-compatible API (e.g. DeepSeek, OpenRouter, vLLM)

Provider, model, base URL, timeout, and API key come from server environment.
API keys are never exposed to the browser or included in API responses.
"""

import os
from typing import Optional


# --- Ollama provider configuration ---
OLLAMA_BASE_URL: str = os.getenv("OLLAMA_BASE_URL", "http://localhost:11434").rstrip("/")
OLLAMA_MODEL: str = os.getenv("OLLAMA_MODEL", "qwen2.5-coder:7b")
OLLAMA_ENABLED: bool = os.getenv("OLLAMA_ENABLED", "true").lower() in ("true", "1", "yes")
OLLAMA_TIMEOUT_SECONDS: float = float(os.getenv("OLLAMA_TIMEOUT_SECONDS", "25.0"))

# --- OpenAI-compatible provider configuration ---
OPENAI_BASE_URL: str = os.getenv("OPENAI_BASE_URL", "").rstrip("/")
OPENAI_API_KEY: Optional[str] = os.getenv("OPENAI_API_KEY") or None
OPENAI_MODEL: str = os.getenv("OPENAI_MODEL", "gpt-4o-mini")
OPENAI_TIMEOUT_SECONDS: float = float(os.getenv("OPENAI_TIMEOUT_SECONDS", "30.0"))
OPENAI_ENABLED: bool = bool(OPENAI_BASE_URL and OPENAI_API_KEY)

# --- Provider selection ---
DEFAULT_PROVIDER: str = os.getenv("ORBIT_DEFAULT_PROVIDER", "ollama")

# --- Conversation context bounds ---
MAX_CONVERSATION_TURNS: int = int(os.getenv("ORBIT_MAX_CONVERSATION_TURNS", "20"))
MAX_EVIDENCE_CHARS: int = int(os.getenv("ORBIT_MAX_EVIDENCE_CHARS", "12000"))
