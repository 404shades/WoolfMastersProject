
# ---- build: compile the jar with the project's own maven wrapper ----
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

# dependencies first: this layer is reused until pom.xml changes, so a code change
# doesn't download every dependency again
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src src
# tests run in CI against a real Postgres, not inside the image build so we are skipping tests here
RUN ./mvnw -B -q package -DskipTests \
    && cp target/*.jar app.jar \
    # split the jar into layers (dependencies change rarely, our code often)
    && java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ---- run: only a JRE and the app, as a normal user ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
USER spring

COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

EXPOSE 8080
# the JVM sizes its heap from the container's memory limit, not the host's
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=4 \
    CMD wget -qO- http://localhost:8080/actuator/health/liveness >/dev/null || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
