# Multi-stage Dockerfile for ORBIT Spring Boot Backend (Java 21)
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder

WORKDIR /build
COPY pom.xml .
# Download dependencies layer for Docker build caching
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Runtime Image
FROM eclipse-temurin:21-jre-alpine AS runner

WORKDIR /app
RUN addgroup -S orbit && adduser -S orbituser -G orbit

# Copy compiled jar from builder
COPY --from=builder /build/target/*.jar app.jar

# kubectl is required only by the optional Spring profile "k8s".
# The official binary is static, so it runs on Alpine without extra libraries.
# Kubernetes 1.37 (Kind default) supports kubectl within n±1 minor version skew.
# v1.37.3 matches the server version; v1.36.7 (n-1) is also supported.
ARG KUBECTL_VERSION=v1.37.3
ARG TARGETARCH
RUN apk add --no-cache curl ca-certificates && \
    curl -fsSLo /usr/local/bin/kubectl \
        "https://dl.k8s.io/release/${KUBECTL_VERSION}/bin/linux/${TARGETARCH:-amd64}/kubectl" && \
    chmod +x /usr/local/bin/kubectl && \
    kubectl version --client && \
    apk del curl && \
    mkdir -p /home/orbituser/.kube && \
    chown -R orbituser:orbit /home/orbituser/.kube

USER orbituser
EXPOSE 8080

# Mount a kubeconfig here (read-only) to run with SPRING_PROFILES_ACTIVE=k8s.
ENV KUBECONFIG=/home/orbituser/.kube/config \
    JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"

HEALTHCHECK --interval=20s --timeout=3s --start-period=30s --retries=3 \
    CMD wget -qO- http://localhost:8080/api/v1/health | grep -q "UP" || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
