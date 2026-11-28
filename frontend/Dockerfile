# Multi-stage Dockerfile for ORBIT Frontend (React 19 + TypeScript + Vite)
FROM node:22-alpine AS builder

WORKDIR /app
COPY package*.json ./
RUN npm ci

COPY . .

# Build against the Nginx reverse proxy on the same origin.
# Vite inlines VITE_* values at build time, so these must be ARGs (not runtime env).
ARG VITE_API_BASE_URL=/api/v1
ARG VITE_USE_MOCK=false
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_USE_MOCK=$VITE_USE_MOCK

RUN npm run build

# Production Nginx Serving Stage
FROM nginx:1.27-alpine AS runner

# Custom Nginx configuration supporting React Router SPA fallback
RUN rm /etc/nginx/conf.d/default.conf && \
    printf 'server {\n\
    listen 80;\n\
    listen 5173;\n\
    server_name _;\n\
    root /usr/share/nginx/html;\n\
    index index.html;\n\
\n\
    location / {\n\
        try_files $uri $uri/ /index.html;\n\
    }\n\
\n\
    location /api/ {\n\
        proxy_pass http://backend:8080/api/;\n\
        proxy_set_header Host $host;\n\
        proxy_set_header X-Real-IP $remote_addr;\n\
    }\n\
\n\
    location /ai/ {\n\
        proxy_pass http://ai-service:8000/ai/;\n\
        proxy_set_header Host $host;\n\
        proxy_set_header X-Real-IP $remote_addr;\n\
    }\n\
}\n' > /etc/nginx/conf.d/orbit.conf

COPY --from=builder /app/dist /usr/share/nginx/html

EXPOSE 80 5173

# Use 127.0.0.1, not localhost: inside the container `localhost` resolves to
# ::1 first, while nginx listens on IPv4 (0.0.0.0:80), so a localhost probe is
# refused and reports a false unhealthy state.
HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 \
    CMD wget -qO- http://127.0.0.1:80/ || exit 1

CMD ["nginx", "-g", "daemon off;"]
