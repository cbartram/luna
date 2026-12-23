# syntax=docker/dockerfile:1

# Builds an image that runs the Luna game server. See docker/README.md for how to use it.
ARG JAVA_VERSION=21

# The build, cache and map stages produce platform independent files, so they run natively even when the image is built
# for another architecture.
FROM --platform=$BUILDPLATFORM eclipse-temurin:${JAVA_VERSION}-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle

RUN sed -i 's/\r$//' gradlew && chmod +x gradlew
COPY src ./src
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon installDist

FROM --platform=$BUILDPLATFORM eclipse-temurin:${JAVA_VERSION}-jdk AS cache
# The game cache is not in the repository. cache.properties names the one that CI tests against, and these two arguments
# replace it with another.
ARG LUNA_CACHE_URL=
ARG LUNA_CACHE_SHA256=
WORKDIR /cache
COPY cache.properties ./
RUN sed -i 's/\r$//' cache.properties && . ./cache.properties \
    && curl -fsSL -o /tmp/luna-cache.zip "${LUNA_CACHE_URL:-$url}" \
    && echo "${LUNA_CACHE_SHA256:-$sha256}  /tmp/luna-cache.zip" | sha256sum -c - \
    && jar xf /tmp/luna-cache.zip \
    && rm /tmp/luna-cache.zip \
    && if [ -n "$LUNA_CACHE_SHA256" ]; then printf 'version=custom\nsha256=%s\n' "$LUNA_CACHE_SHA256"; \
       else printf 'version=%s-%s\nsha256=%s\n' "$revision" "$version" "$sha256"; fi > cache.properties

# Draws the bot dashboard's world map, which needs the compiled classes, the cache and the settings file they load.
FROM --platform=$BUILDPLATFORM eclipse-temurin:${JAVA_VERSION}-jdk AS map
WORKDIR /map
COPY --from=cache /cache data/game/cache
COPY data/luna.jsonc data/luna.jsonc
COPY --from=build /src/build/install/luna/lib lib
RUN java -Xmx2g -Djava.awt.headless=true -cp 'lib/*' engine.bot.dashboard.DashboardMapRenderer

FROM eclipse-temurin:${JAVA_VERSION}-jre
LABEL org.opencontainers.image.title="Luna" \
      org.opencontainers.image.description="Luna, a RuneScape #377 game server with autonomous player bots" \
      org.opencontainers.image.licenses="MIT"

# The base image already has a user with uid 1000; luna takes over that id so volumes and bind mounts line up.
RUN userdel --remove ubuntu 2>/dev/null || true; \
    groupadd --gid 1000 luna \
    && useradd --uid 1000 --gid luna --home-dir /var/lib/luna --no-create-home --shell /usr/sbin/nologin luna \
    && install -d -o luna -g luna /var/lib/luna

# What changes least comes first, so that a new image shares as many layers as possible with the one before it.
COPY --from=cache /cache /opt/luna/data/game/cache
COPY data /opt/luna/data
COPY --from=map /map/data/dashboard /opt/luna/data/dashboard
COPY --from=build /src/build/install/luna/lib /opt/luna/lib
COPY docker/entrypoint.sh /opt/luna/docker/entrypoint.sh

RUN sed -i 's/\r$//' /opt/luna/docker/entrypoint.sh && chmod 0755 /opt/luna/docker/entrypoint.sh

# LUNA_* variables override settings in data/luna.jsonc. A container is only reachable through its network interface,
# so both listeners bind to every address.
ENV LUNA_GAME_BIND_ADDRESS=0.0.0.0 \
    LUNA_GAME_WEBSOCKET_BIND_ADDRESS=0.0.0.0 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:InitiatingHeapOccupancyPercent=35"

# Everything the server reads and writes lives under ./data, so the working directory is the persistent volume.
WORKDIR /var/lib/luna
VOLUME /var/lib/luna
USER luna

EXPOSE 43594 43595
ENTRYPOINT ["/opt/luna/docker/entrypoint.sh"]
