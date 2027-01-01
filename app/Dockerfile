# Build context is the repository root:
#   docker build -f app/Dockerfile -t ironledger .
#
# Both base images are pinned by digest so that a moved tag cannot change what
# is built. Dependabot proposes digest updates.

# ---- Build ------------------------------------------------------------------
FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY app/pom.xml app/pom.xml
COPY app/src app/src

# The Maven repository is a build cache mount: reused between builds, never
# part of a layer. Tests run in CI before an image is built, against real
# services that are not available inside a build container.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -pl app -am package -DskipTests

# Split the executable JAR into layers ordered from least to most often changed.
RUN java -Djarmode=tools -jar app/target/ironledger.jar \
      extract --layers --destination /workspace/layers

# ---- Runtime ----------------------------------------------------------------
# Distroless: a JRE and nothing else. No shell, no package manager, non-root.
FROM gcr.io/distroless/java25-debian13:nonroot@sha256:1824306a43ade0e23658a606e8b6bd4422778a5e5d437cfc7c4035dce32396ca

LABEL org.opencontainers.image.title="ironledger" \
      org.opencontainers.image.description="Security-first digital wallet and payments platform" \
      org.opencontainers.image.source="https://github.com/Daniel-TheProgrammer/ironledger"

WORKDIR /app
COPY --from=build /workspace/layers/dependencies/ ./
COPY --from=build /workspace/layers/spring-boot-loader/ ./
COPY --from=build /workspace/layers/snapshot-dependencies/ ./
COPY --from=build /workspace/layers/application/ ./

# API and management ports. Neither needs privileges to bind.
EXPOSE 8080 9090
USER 65532:65532

ENTRYPOINT ["java", \
            "-XX:MaxRAMPercentage=75.0", \
            "-XX:+ExitOnOutOfMemoryError", \
            "-Djava.io.tmpdir=/tmp", \
            "-jar", "/app/ironledger.jar"]
