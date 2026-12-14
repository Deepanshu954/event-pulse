# Stage 1: Build Spring Boot layered JAR and custom minimal JRE
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:resolve -DincludeScope=runtime -B

COPY src ./src
RUN ./mvnw clean package -DskipTests -B && \
    java -Djarmode=layertools -jar target/*.jar extract && \
    jlink \
      --add-modules java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.ec,jdk.management,jdk.unsupported \
      --strip-debug \
      --no-man-pages \
      --no-header-files \
      --compress=zip-6 \
      --output /opt/jre-minimal

# Stage 2: Minimal non-root JRE runtime
FROM alpine:3.21 AS runner
WORKDIR /app

RUN apk add --no-cache libstdc++ tzdata wget zlib && \
    addgroup -S spring && adduser -S spring -G spring

ENV JAVA_HOME=/opt/jre-minimal
ENV PATH="${JAVA_HOME}/bin:${PATH}"

COPY --from=builder /opt/jre-minimal /opt/jre-minimal
COPY --from=builder /app/dependencies/ ./
COPY --from=builder /app/spring-boot-loader/ ./
COPY --from=builder /app/snapshot-dependencies/ ./
COPY --from=builder /app/application/ ./

USER spring:spring

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=3s --start-period=25s --retries=5 \
  CMD wget -qO- "http://127.0.0.1:${PORT:-8080}/actuator/health/readiness" || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "org.springframework.boot.loader.launch.JarLauncher"]
