import httpx
import pytest

from app import providers


class FakeResponse:
    status_code = 200

    def __init__(self, payload):
        self.payload = payload

    def raise_for_status(self):
        return None

    def json(self):
        return self.payload


def test_openai_compatible_provider_routes_configured_model_and_key(monkeypatch):
    monkeypatch.setattr(providers, "provider_catalog", lambda: {
        "openai-compatible": {"configured": True},
    })
    monkeypatch.setattr(providers, "OPENAI_COMPATIBLE_BASE_URL", "https://api.example.test/v1")
    monkeypatch.setattr(providers, "OPENAI_COMPATIBLE_MODEL", "model-a")
    monkeypatch.setattr(providers, "OPENAI_COMPATIBLE_API_KEY", "server-secret")
    captured = {}

    def fake_post(url, **kwargs):
        captured.update(url=url, **kwargs)
        return FakeResponse({"model": "model-a", "choices": [{"message": {"content": "hello"}}]})

    monkeypatch.setattr(providers.httpx, "post", fake_post)
    text, model = providers.invoke_chat("openai-compatible", [{"role": "user", "content": "hi"}], True)

    assert text == "hello"
    assert model == "model-a"
    assert captured["url"] == "https://api.example.test/v1/chat/completions"
    assert captured["headers"]["Authorization"] == "Bearer server-secret"
    assert captured["json"]["response_format"] == {"type": "json_object"}


def test_ollama_provider_uses_local_chat_endpoint(monkeypatch):
    monkeypatch.setattr(providers, "provider_catalog", lambda: {"ollama": {"configured": True}})
    monkeypatch.setattr(providers, "OLLAMA_BASE_URL", "http://ollama:11434")
    monkeypatch.setattr(providers, "OLLAMA_MODEL", "qwen-local:4b")
    monkeypatch.setattr(providers, "OLLAMA_NUM_CTX", 16384)
    monkeypatch.setattr(providers, "OLLAMA_TIMEOUT_SECONDS", 90)
    captured = {}

    def fake_post(url, **kwargs):
        captured.update(url=url, **kwargs)
        return FakeResponse({"model": "qwen-local:4b", "message": {"content": "{\"answer\":\"ok\",\"proposal\":null}"}})

    monkeypatch.setattr(providers.httpx, "post", fake_post)
    text, model = providers.invoke_chat("ollama", [{"role": "user", "content": "hi"}], True)

    assert model == "qwen-local:4b"
    assert captured["url"] == "http://ollama:11434/api/chat"
    assert captured["json"]["format"] == "json"
    assert captured["json"]["options"]["num_ctx"] == 16384
    assert captured["json"]["options"]["num_predict"] == 768
    assert captured["timeout"] == 90


def test_provider_timeout_returns_stable_message_without_request_details(monkeypatch):
    monkeypatch.setattr(providers, "provider_catalog", lambda: {"ollama": {"configured": True}})

    def timeout(*_args, **_kwargs):
        raise httpx.TimeoutException("server-secret leaked by upstream")

    monkeypatch.setattr(providers.httpx, "post", timeout)
    with pytest.raises(providers.ProviderUnavailable) as error:
        providers.invoke_chat("ollama", [{"role": "user", "content": "hi"}])

    assert str(error.value) == "The selected AI provider is unavailable or returned an invalid response."
    assert "server-secret" not in str(error.value)


def test_unknown_or_unconfigured_provider_fails_closed(monkeypatch):
    monkeypatch.setattr(providers, "provider_catalog", lambda: {"ollama": {"configured": False}})

    with pytest.raises(providers.ProviderUnavailable, match="not configured"):
        providers.invoke_chat("ollama", [{"role": "user", "content": "hi"}])
    with pytest.raises(providers.ProviderUnavailable, match="Unknown"):
        providers.invoke_chat("invented", [{"role": "user", "content": "hi"}])
