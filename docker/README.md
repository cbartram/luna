# Running Luna in Docker

The image compiles the server, downloads the revision 377 cache, and runs Luna as an unprivileged user. Everything the
server writes, such as saves, bot state, logs and security keys, lives on one volume mounted at `/var/lib/luna`.

## Quick start

```bash
docker compose up -d
docker compose logs -f luna
```

The server is ready when it logs `Luna is now online on port 43594`. The first start takes a minute or two, because the
server loads the cache and every plugin, then generates the bots' web walking graph.

Without Compose:

```bash
docker build -t luna .
docker run -d --name luna -p 43594:43594 -v luna-data:/var/lib/luna --stop-timeout 90 luna
```

Connect with the [Luna client](https://github.com/luna-rs/luna-client) by setting `connectHost` in its
`client.properties` to the Docker host. The default `127.0.0.1` works for a container on the same machine.

Stop the server with `docker compose stop` or `docker stop`. Luna saves every player and bot before it exits, which can
take longer than Docker's default of 10 seconds, so give it time (`stop_grace_period` in `compose.yaml`, or
`--stop-timeout`). The server runs as uid 1000, so if you bind mount a host folder instead of using a named volume,
that user has to be able to write to it.

## How the data folder is kept up to date

Luna reads its game definitions from `data/` and writes its saves to the same folder, so the volume holds both. At
every start, before Luna runs, the entrypoint:

1. Copies every file under `data/` in the image onto the volume, so definitions always match the code in the image.
2. Deletes files that an earlier image shipped and this one does not, the same way `git pull` would. The list of
   shipped files is kept in `/var/lib/luna/.luna-image-files`.
3. Copies every file mounted under `/etc/luna` to the same path under `data/`, as described in the next section.
4. Leaves everything else alone: player and bot saves, the economy, clans, logs, and the bank PIN and IP hashing keys
   in `/var/lib/luna/.config/luna-security`.

`data/net/blacklisted_addresses.txt` is the exception to step 1. Luna writes IP bans to it, so the image only provides
it when it does not exist yet.

This means an edit to a shipped file on the volume, such as `data/luna.jsonc`, lasts only until the next start. Change
settings with environment variables or mount your own file under `/etc/luna` instead, as described below.

To upgrade, build or pull the new image and recreate the container. Back up the whole volume, not just the saves:
bank PINs and IP bans cannot be read without the keys in `.config/luna-security`.

## Settings

Luna reads an environment variable for every setting in `data/luna.jsonc`, and the variable takes precedence over the
file. Its name is `LUNA_` followed by the setting's path in upper case, joined by underscores, so `game.runtime_mode`
is `LUNA_GAME_RUNTIME_MODE` and `bots.base_online_count` is `LUNA_BOTS_BASE_ONLINE_COUNT`. Booleans take `true` or
`false`, enum names are not case sensitive, and lists take a comma separated value or a JSON array. An empty variable
is ignored, so an empty list is written `[]`. For example:

```yaml
environment:
  LUNA_GAME_RUNTIME_MODE: PRODUCTION
  LUNA_GAME_DEVELOPER_USERNAMES: "alice,bob"
  LUNA_BOTS_BASE_ONLINE_COUNT: "100"
```

Settings you don't name keep the values in the file, including ones added by later versions. At startup Luna logs the
names of the variables it applied, without their values. It warns about a variable that starts with a section name,
such as `LUNA_GAME_` or `LUNA_BOTS_`, but matches no setting, which usually means a typo. To read the settings and their descriptions:

```bash
docker run --rm --entrypoint cat luna /opt/luna/data/luna.jsonc
```

The image sets `LUNA_GAME_BIND_ADDRESS` and `LUNA_GAME_WEBSOCKET_BIND_ADDRESS` to `0.0.0.0`, because a container is only
reachable through its network interface.

`JAVA_OPTS` sets the JVM options. The default, `-XX:MaxRAMPercentage=75 -XX:+UseG1GC -XX:MaxGCPauseMillis=20
-XX:InitiatingHeapOccupancyPercent=35`, sizes the heap to 75% of the container's memory limit. Give the container a
memory limit, or set `-Xmx` directly. The [benchmarks](../data/benchmarks) ran 1,500 bots with a 6 GiB heap.

## Replacing shipped files

Files mounted under `/etc/luna` are copied to the same path under `data/` at every start, after the image's files, so
`/etc/luna/luna.jsonc` replaces `data/luna.jsonc` and `/etc/luna/game/world/npc_spawns.jsonc` replaces the NPC spawns.
Environment variables still take precedence over a replaced `luna.jsonc`. To manage the whole settings file yourself:

```yaml
volumes:
  - luna-data:/var/lib/luna
  - ./luna.jsonc:/etc/luna/luna.jsonc:ro
```

A replaced `luna.jsonc` has to keep up with settings that new versions add, which environment variables avoid. When
you stop mounting a file the image ships, the next start restores the image's version. A copied file the image does
not ship stays on the volume until you delete it.

Mount files under `/etc/luna` rather than inside `/var/lib/luna/data`. A mount inside the volume makes the container
runtime create its folders as root, which the server cannot write to, so the container would stop at its first start.
The entrypoint never writes or deletes a file that is mounted inside `data/` anyway.

## RSA keys

The image ships the repository's development key pair, which matches the default client. Anyone can read that private
key, so a public server needs its own pair. Generate one with `./gradlew rsakeygen`, mount the private key, and build
your client with the public key:

```yaml
volumes:
  - luna-data:/var/lib/luna
  - ./rsapriv.json:/etc/luna/net/rsa/rsapriv.json:ro
```

## Players behind a proxy

Luna accepts `connection_limit` connections (2 by default) from each source address. When something in front of the
server replaces the player's address with its own, such as a Kubernetes proxy or a load balancer that does not keep
client addresses, every player shares that proxy's address. Raise the limit in that case, for example with
`LUNA_GAME_CONNECTION_LIMIT=50`, and keep in mind that an IP ban would then block the proxy.

## Browser client

The optional WebSocket listener for the browser client is off by default. Enable it with environment variables, set
`allowed_origins` to your website, and publish port 43595:

```yaml
ports:
  - "43594:43594"
  - "43595:43595"
environment:
  LUNA_GAME_WEBSOCKET_ENABLED: "true"
  LUNA_GAME_WEBSOCKET_ALLOWED_ORIGINS: "https://play.example.com"
```

The listener does not handle TLS, so a public HTTPS site needs a proxy in front of it. See the
`io.luna.net.websocket` package documentation for the other settings.

## Building with another cache

The cache comes from the `luna-client` release that CI tests against. To use another one, pass its URL and SHA-256:

```bash
docker build -t luna --build-arg LUNA_CACHE_URL=https://example.com/cache.zip --build-arg LUNA_CACHE_SHA256=<hash> .
```

## Running another command

Arguments to the container replace the server command, and run after the data folder is prepared. For example, to
open a shell on the volume while the server is stopped:

```bash
docker compose run --rm luna bash
```
