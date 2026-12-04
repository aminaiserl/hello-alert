# --- Build: compile the Spring Boot fat jar (tests run in CI, not in the image build) ---
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Resolve Gradle and dependencies first so this layer stays cached while only sources change.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon --quiet dependencies --configuration runtimeClasspath > /dev/null

COPY src src
RUN ./gradlew --no-daemon bootJar -x test \
    && cp "$(find build/libs -name '*.jar' ! -name '*-plain.jar' | head -n 1)" /workspace/app.jar

# --- Runtime: slim JRE, non-root ---
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S helloalert && adduser -S -G helloalert helloalert
WORKDIR /app
COPY --from=build --chown=helloalert:helloalert /workspace/app.jar app.jar
USER helloalert
EXPOSE 8080
# BusyBox wget (part of the Alpine base) serves the compose health check.
# Add JVM flags with JAVA_TOOL_OPTIONS.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
