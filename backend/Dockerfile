FROM maven:3.9-eclipse-temurin-17-alpine AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src src
RUN mvn package -Dmaven.test.skip=true -B

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S vinda && adduser -S vinda -G vinda
COPY --from=build /app/target/*.jar app.jar
# D-06 perms fix: create /app/logs BEFORE chown so Docker volume init inherits vinda ownership.
# When a named volume is empty, Docker copies the image directory contents + perms into it on first mount.
# Without this, a fresh volume gets root:root from the host and backend cannot write logs.
# NOTE: Alpine adduser -S assigns UID=100, GID=101 (NOT 1000). Volume chown must use 100:101.
RUN mkdir -p /app/logs && chown -R vinda:vinda /app
USER vinda
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
