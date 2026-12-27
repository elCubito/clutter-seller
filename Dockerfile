# Image for the NAS (linux/amd64). It contains Claude Code, which is not open source: keep the image private.

FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /src
COPY . .
# Tests run in CI. Maven also builds the frontend, with a Node of its own.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp package -DskipTests \
    && java -Djarmode=tools -jar target/*.jar extract --layers --destination /extracted --application-filename application.jar

FROM eclipse-temurin:25-jre-noble
# Pinned, because scripts/smoke-test.sh has shown that this version runs on a CPU without AVX, like the one in the
# DS220+. Many versions do not, so repeat the test when changing it.
ARG CLAUDE_CODE_VERSION=2.1.358-1
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl gnupg \
    && curl -fsSL https://downloads.claude.ai/keys/claude-code.asc -o /usr/share/keyrings/claude-code.asc \
    && gpg --show-keys --with-colons /usr/share/keyrings/claude-code.asc | grep -q 31DDDE24DDFAB679F42D7BD2BAA929FF1A7ECACE \
    && echo "deb [signed-by=/usr/share/keyrings/claude-code.asc] https://downloads.claude.ai/claude-code/apt/latest latest main" \
        > /etc/apt/sources.list.d/claude-code.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends claude-code=${CLAUDE_CODE_VERSION} \
    && apt-get purge -y --auto-remove gnupg \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --uid 10001 --create-home clutter \
    && install -d -o clutter -g clutter /data/photos

WORKDIR /application
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./

USER clutter
ENV CLUTTER_PHOTOS_STORAGE_DIR=/data/photos
# One decoded photo of 50 megapixels takes about 200 MB.
ENV JAVA_TOOL_OPTIONS="-Xmx768m -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s CMD ["curl", "-fsS", "http://localhost:8080/actuator/health"]
ENTRYPOINT ["java", "-jar", "application.jar"]
