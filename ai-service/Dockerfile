# Multi-stage Dockerfile for ORBIT AI Service (FastAPI + LangGraph + Ollama client)
FROM python:3.12-slim AS builder

WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir --prefix=/install -r requirements.txt

# Runtime Image
FROM python:3.12-slim AS runner

WORKDIR /app
RUN useradd -u 10001 -r -s /bin/false appuser

COPY --from=builder /install /usr/local
COPY app ./app

USER appuser
EXPOSE 8000

ENV PYTHONUNBUFFERED=1 \
    OLLAMA_BASE_URL="http://host.docker.internal:11434" \
    OLLAMA_MODEL="qwen3.5:4b-q4_K_M" \
    OLLAMA_NUM_CTX=16384 \
    OLLAMA_TIMEOUT_SECONDS=90.0

HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/ai/v1/health')" || exit 1

ENTRYPOINT ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
