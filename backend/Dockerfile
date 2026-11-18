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

USER orbituser
EXPOSE 8080

ENV JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"

HEALTHCHECK --interval=20s --timeout=3s --start-period=30s --retries=3 \
    CMD wget -qO- http://localhost:8080/api/v1/health | grep -q "UP" || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
