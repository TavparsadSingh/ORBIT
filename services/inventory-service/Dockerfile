# Multi-stage slim Dockerfile for inventory-service
FROM python:3.12-slim AS builder

WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir --prefix=/install -r requirements.txt

FROM python:3.12-slim AS runner

WORKDIR /app
RUN useradd -u 10001 -r -s /bin/false appuser

COPY --from=builder /install /usr/local
COPY app.py .

USER appuser
EXPOSE 8000

ENV PYTHONUNBUFFERED=1 \
    SERVICE_VERSION=v1.0.0

HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/health')" || exit 1

ENTRYPOINT ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000"]
