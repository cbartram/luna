# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Luna is a RuneScape revision 377 (2006 era) game server with autonomous player bots. The engine is Java 21 and the
content is Kotlin scripts. This repo is a fork: `origin` is `cbartram/luna`, `upstream` is `luna-rs/luna` (main
author lare96). The client lives in a separate repo, `luna-client`, usually cloned beside this one.

## Commands

```bash
./gradlew run                     # compile and start the server on 127.0.0.1:43594
./gradlew classes                 # compile check only (about 30 seconds after a small change, 9 minutes in a new worktree)
./gradlew test                    # full suite, about 3,800 tests. Not while you work, see "Run only related tests"
./gradlew test --tests "*PlayerTradeCashAndBuyingTest"          # one class
./gradlew test --tests api.bot.action.trading.SomeTest          # one class by full name
./gradlew pkFights                # tests of bots that fight players, in a real world without a network (40 seconds)
./gradlew pkBench -PpkFights=1000 # who beats whom with the same gear, for each skill and combat bracket (200 fights if not told)
./gradlew installCache            # install the cache of cache.properties into data/game/cache (run, test and renderWebWalkMap depend on it)
./gradlew installCache -PcacheZip=path/to/cache.zip              # a cache of your own, or offline
python -I data/tools/maps/release.py 1.1.0                       # build the next version of the cache, see docs/CACHE.md
./gradlew renderWebWalkMap -Pplane=0 -Pscale=3                  # PNG of the bot walking graph
./gradlew renderDashboardMap      # world map images of the bot dashboard, into data/dashboard/map (the Docker image has them)
./gradlew rsakeygen -PrsaOutputDir=data/net/rsa                 # login key of this checkout, needed once before the first run
./gradlew installDist             # runnable distribution in build/install/luna
docker build -t luna:dev .
LUNA_BOTS_BASE_ONLINE_COUNT=20 ./gradlew run                     # fewer bots: faster start, readable log
```

There is no linter or formatter configured. `gradle/gradle-daemon-jvm.properties` pins the Gradle daemon to JDK 21
(downloaded if missing), so builds do not depend on `JAVA_HOME`. If an IDE build fails with
`Unresolved reference: ceilDiv`, its Gradle JVM is older than 21.

Test reports: `build/reports/tests/test/index.html`, raw XML in `build/test-results/test/`.

## Architecture

### Source layout

`build.gradle.kts` sets four Kotlin source roots: `src/main/java`, `src/main/kotlin/api`, `src/main/kotlin/engine`
and `src/main/kotlin/game`. That is why folders repeat (`src/main/kotlin/game/game/...`): the first name is the source
root and the second starts the package. Kotlin packages are `api.*`, `engine.*` and `game.*`.

* `src/main/java/io/luna/` Java engine: game loop, world, entities, Netty networking, persistence, cache decoding, bot core (`game/model/mob/bot`).
* `api` Kotlin DSLs and helpers that scripts are written with. `api.predef` provides the globals (`world`, `ctx`, `logger`) and the event DSL (`on(Event::class)`, `cmd`, `button`, `npc1..npc4`, `object1..object5`, `item1..item5`, `useItem`).
* `engine` core systems written as scripts: banking, trading, combat, bot coordinators, gear, economy.
* `game` content: skills, quests, minigames, NPCs, objects, commands, bot scripts.

### Boot

`io.luna.Luna` loads settings, then `LunaServer.init()`: locks the world directory, scans the classpath with
ClassGraph, opens the cache and runs the decoders, runs the file parsers for `data/game/def`, then starts
`GameService`. Its startup (`GameService.running()`) loads every plugin (`PluginBootstrap`), starts the world, and
runs the scripts listening for `ServerLaunchEvent`, then `ServerReadyEvent`. Only after those finish does
`LunaServer` bind Netty (plus an optional WebSocket listener for upstream's browser client, which this fork does not use). The server is up when it logs
`Luna is now online on port 43594`; a plugin load failure stops it before that line.

`GameService` ticks every 600 ms: coroutine tasks, cross thread sync tasks, then `World.process()` (logins and
logouts, scheduled tasks, pre sync including bot brains, parallel update encoding, post sync).

### Plugins

A plugin is a folder with an `info.plugin.kts` (name, description, authors) and any number of `.kts` scripts that
register handlers at startup. Scripts are compiled with the server (`-Xallow-any-scripts-in-source-roots`) and found
by the ClassGraph scan, never by file name, so every change needs a restart. Scripts reach the engine through
`api.predef`, which reads the static `PluginBootstrap.bindings`. The fastest way to build something is to find the
closest existing plugin and read it.

### Bots

* A `Bot` is a `Player` with an in memory `BotClient`. Bots act by building real client packets that go through the same `GameMessageReader`s as a human client. Movement is the exception and calls the navigator directly.
* Each tick `Bot.process()` runs speech, then `BotReflex` (eat, loot, death, retaliation; a fired reflex ends the tick), then injectors, then the top of the coroutine script stack. Only when the stack is empty does `BotBrain` make a weighted roll over the 11 `BotActivity` values, each mapped to a coordinator under `src/main/kotlin/engine/engine/bot/coordinator/` that pushes scripts (`src/main/kotlin/api/api/bot/script/`).
* Weights come from the personality templates in `data/game/bots/personalities.jsonc`, plus memory and goals. Chat comes from phrase pools in `data/game/bots/speech/`.
* Bot wants: `addWantedItem` is a temporary want that `rebalanceWantedItems` sweeps away once owned; `raiseWantedItemTarget` is a saved explicit target restocked forever; `BotTradeIntentions.recordStockTarget` is an activity need that expires after 30 minutes (2 hours for some personalities). A script that needs an item for one activity should use `recordStockTarget`.
* When bots are enabled (`bots.base_online_count` above 0), `webWalkGenerate.kts` rebuilds the web walk graph from the cache on `ServerReadyEvent`, so it delays going online. The output in `data/game/bots/webwalk/` is gitignored; only the hand written `waypoints_manual.json` and `fairy_rings.json` are tracked. Planning is Dijkstra in `api/bot/webwalk/plan/WebWalkPlanner.kt`.
* How well a bot fights players is a hidden skill of its account (`BotPkSkill`, `BotPreference.getPkSkill()`), apart from its personality. Every number behind it is in `PkSkillTuning`. After a change there, run `pkBench`: a master should beat a lackluster bot in 80 to 90% of the fights and an ordinary one in 65 to 75%. Bots judge an opponent by `Player.getLook()`, which is what other clients show, never by its live state.
* In development mode each bot logs its decisions to `data/game/bots/logs/`. That is the first place to look when a bot misbehaves.

### Data and settings

* `data/luna.jsonc` holds every setting. Keys map to `LunaSettings` fields through Gson `LOWER_CASE_WITH_UNDERSCORES`, and unknown keys are ignored silently. Any setting can be overridden with `LUNA_` plus its path in upper case (`LUNA_GAME_PORT` sets `game.port`). `LunaSettingsLoaderTest` fails when a shipped key matches no field.
* `data/game/def/` holds definitions (`items.jsonc` and others), `data/game/world/` spawns and doors, `data/dumps/items.json` the item dump that test fixtures load.
* NPCs and animations that `data/tools/maps` imports into the cache have other numbers after every import that changes the list. Name them by their Old School number: `old_school_id` in the data files, `ImportedNpcs.npc(id)` in scripts.
* The game cache is not committed. `cache.properties` names its version (`243-1.0.0`: the Old School revision the newer areas come from, then our own version), SHA-256 and URL. `installCache`, the `Dockerfile` and CI read it from there. `luna-client` holds an identical copy, and both sides need the same version. `installCache` also takes `-PcacheUrl` with `-PcacheSha256`. Everything about it is in `docs/CACHE.md`.
* The pinned cache is the 377 one with the newer map areas that `data/tools/maps` adds. It is hosted in the public bucket `luna-static` on the homelab's SeaweedFS, as `cache/luna-cache-<revision>-<version>.zip`. Up to `243-1.0.0` the files are named `cache/<first 12 characters of the SHA-256>/luna-cache.zip`. Never edit `version`, `sha256` or `url` by hand and never upload by hand: `release.py` writes them, and `.github/workflows/cache.yml` builds the zip again from the tag `cache-<revision>-<version>` and publishes it. Published files are never replaced, because older commits name them. The unchanged 377 cache is still in upstream's `luna-client` release `v1.0`.
* `installCache` replaces the installed cache when `cache.properties` names another version. `data/game/cache/cache.properties` says what is installed. A cache of your own (`version=custom`, or no such file) stays until you delete `data/game/cache`, and Gradle prints a line about it. A server and a client with different caches run without an error and show different maps.
* No login key is committed or in the image, and the server refuses to start without `data/net/rsa/rsapriv.json` (gitignored). A new worktree needs its own, or a copy of the main checkout's. The client's `rsaModulus` has to be from the same pair. See `data/net/rsa/README.md`.
* Runtime writes go under `data/` (saves, bot logs, generated web walk files, economy prices) and `~/.config/luna-security`. The bank PIN and IP hash keys there are named by mode (`development-bank-pin.key` in DEVELOPMENT, `bank-pin.key` otherwise), so switching `game.runtime_mode` after players set PINs stops startup.

## Tests

JUnit 5, Mockito and kotlinx coroutines test, in `src/test/java` and `src/test/kotlin`.

### Run only related tests

While you work, run only the tests that cover what you changed, never the full suite. This keeps a task small and in scope. The full suite takes many times longer and says nothing useful about code that you did not touch.

* Related tests are the ones you added or changed, and the ones that use the classes you changed: `grep -rlE "ClassA|ClassB" src/test`.
* Name them all in one build: `./gradlew test --tests "*BotExchangeBuyingTest" --tests "api.bot.action.trading.*"`. For a change without tests, `./gradlew classes` is enough.
* If a test fails that has nothing to do with your change, tell Christian about it and leave it alone.
* `-PtestForks=1` runs the tests in one process, which shows tests that leak memory.

### Before a push to master

CI does not run the server's tests, because they take too much memory and time there. It builds, publishes and deploys whatever reaches `master`, so a failure that nobody saw here goes live.

* Merge the newest `origin/master`, then run the full suite once on exactly the commit you push: `LUNA_REQUIRE_377_CACHE=true ./gradlew test --rerun`. `--rerun` because `test` does not declare the `data/` files it reads.
* Push only when it is green. If `master` moved meanwhile, merge it and run the tests related to both changes, not the full suite again.
* Several finished changes can share one run. Changes to Markdown, `docs/` or workflows alone need none.
* Push the tag of a new cache only after a green run with its zip (`-PcacheZip=`), because a published cache never changes.

### Writing tests

* The full suite runs in three processes, with no `forkEvery`, so test classes share a JVM. A class that relies on definitions another class loaded passes in the suite and fails alone, so run every new class alone too. Gradle runs last run's failures first, so one broken isolated run can reorder the next full run.
* Fixtures: `ScriptFixtures.initialize()` injects a mocked `LunaContext` into `PluginBootstrap` so `api.predef` works without a server; `InventoryProductionFixtures.initialize()`, `initializeCombat()` (needed for anything touching `BotGearSelector`) and `bot()` build mocked bots with real inventories and banks.
* Tests that need map data call `TestCache.require377()`: skipped when the cache is missing, failed with `LUNA_REQUIRE_377_CACHE=true`.
* Write `= runBlocking<Unit> { ... }`. A test whose body returns a value is silently skipped by JUnit.
* Failures inside `runTest` report the wrapper's line. Read `build/test-results/test/TEST-<class>.xml` for the real one. Hundreds of `NoClassDefFoundError ... PropertiesPredefKt` mean an earlier `ExceptionInInitializerError`; find the first one.

## Pitfalls

* `ClientPacketValidator` drops every click on a widget the server has not opened, before any script runs, and only for real players: bots skip it, so tests and bot runs look fine. A new button that the client draws itself (a virtual id such as 20020) must be added to `io.luna.net.client.DrawnClientControls`, and tried with a real client.
* A script and a class cannot share a name: `enchantedGem.kts` compiles to class `EnchantedGem`, so `object EnchantedGem` fails with `Redeclaration`. Convention: verb prefixed script beside a noun object (`activateEnchantedGem.kts` with `EnchantedGem.kt`).
* Every `.kts` in the source tree is compiled, including untracked or `.git/info/exclude`d test command files left over from another branch.
* Name lookups (`Item.findId`, the shop DSL's `"Name" x n`) only match tradeable items. Use ids for untradeable items, or plugin loading fails at boot. Neither the tests nor CI start the server, so they never catch a boot failure; run the server after changing items or shops.
* `CommandEvent.getInputFrom(index)` throws when there are no arguments at or after `index`; check `args.size` first.
* Only one server can run per checkout (`data/net/ip-address-migration.lock`). Use a second clone or Docker for a second world.
* Build one worktree at a time. Kotlin compiles in a daemon that the builds of all worktrees can share (`gradle.properties`, up to 12 GB, about 7 GB after one full compile). Do not pass your own `kotlin.daemon.jvmargs`, which can start a second one.
* Take a free compiled worktree instead of making a new one, which has to compile everything first. See "Instructions" below.
* Keep `kotlin.compiler.execution.strategy=in-process`, which upstream uses, out of `gradle.properties`. It compiles all of Kotlin again after every change.
* On Windows, Ctrl+C on `./gradlew run` kills the server without the final save. Use `::shutdown` or `::saveall` first.

## Git workflow

* Branches for upstream PRs are based on `upstream/master` only. Merge them into the fork's `master`, never the other way round: the fork PR and the upstream PR share the head branch, so fork only work would leak upstream. To update one, rebase onto `upstream/master`.
* When Christian asks to sync with upstream, that covers `luna-client` too unless only one repo is named. The client fork has no browser client: its sync always ends with `git rm -rf --ignore-unmatch browser`, see "Syncing with upstream" in its `CLAUDE.md`.
* After a sync, look for upstream checks that reject what the fork's client sends on purpose. Git reports no conflict for those.
* Check a merge's conflict resolutions with `git show --remerge-diff <merge>` and compile before merging.
* `cache.properties`, `docs/CACHE.md`, `cache.yml` and `data/tools/maps` are fork only too. A PR to upstream keeps upstream's URL and SHA-256, which are in `Dockerfile` and `gradle/cache.gradle.kts` there.
* The fork trimmed files that upstream still has. After every sync, also when there were no conflicts, run `git rm -rf --ignore-unmatch data/benchmarks data/tools/benchmark data/resources/marketplace.gif run.bat data/dumps/npcs.json data/dumps/objects.json data/dumps/widgets.json data/dumps/varbits.json data/dumps/varps.json data/net/rsa/rsapriv.json data/net/rsa/rsapub.json`. `::dump` in game writes the dumps again when you need them.
* `.github/workflows/ci.yml` is fork only and must stay out of upstream PRs. It replaces upstream's `gradle.yml`, which the fork deletes, so an upstream merge that changes `gradle.yml` stops on a modify/delete conflict: resolve it with `git rm .github/workflows/gradle.yml`.
* Upstream's CONTRIBUTING asks for one change per commit, an `Issue: #123` line when relevant, `@author` tags in new `.java` and `.kt` files, and no whitespace only changes.
* CI is `ci.yml`, in two jobs. `Build and publish` restores the classes of the last `master` build, so that Kotlin only compiles what changed, runs `./gradlew installDist installCache` without Gradle's build cache, but not the server's tests (see "Before a push to master"), packs the jars and the cache into the amd64 image (named build contexts replace the Dockerfile's `build` and `cache` stages) and, outside pull requests, publishes `ghcr.io/cbartram/luna` as `latest` and `sha-<7 char commit>`. `Deploy to homelab` runs on `master` only, in the `homelab` environment: it joins the tailnet, sets the ArgoCD app `luna` to the `sha-` tag of the newest `master` commit that has an image, syncs and waits for it to be healthy. It never replaces a newer deployed commit with an older one, so re-running an old run cannot roll back; roll back by hand with `argocd app set luna -p image.tag=sha-<commit>`. Pushes that change only Markdown or `docs/` skip the whole workflow; run it by hand (`gh workflow run ci.yml --repo cbartram/luna`) to deploy anyway.
* If a CI run fails with `NoSuchMethodError` or `NoClassDefFoundError` for code that exists, suspect the restored classes: `gh workflow run ci.yml --repo cbartram/luna -f clean=true` compiles everything again and becomes the base of the next runs.
* `cache.yml` is about the game cache only. A tag `cache-<revision>-<version>` builds and publishes it, without the server's tests, and deploys nothing. The order for a new cache is tag, then `luna-client`, then luna `master`.

More docs: `docs/DEVELOPMENT.md`, `docs/GETTING_STARTED.md`, `docs/SAVED_LOGINS.md`, `docker/README.md`, and the upstream wiki
(https://github.com/luna-rs/luna/wiki) for plugins, events and bots in depth.

## Instructions

It is okay to commit and push directly to master in this specific project. Do not create feature branches for things unless specifically asked to do so.
When launching the client to test with always turn all the sound off both at the login screen and in game before running your tests.

There may be many agents working on this project at the same time. Ensure you are coordinating your changes with them and working in separate worktrees to ensure no changes get overwritten
and that changes get committed and pushed to master in an orderly fashion.

When you finish work in a worktree and it is pushed to `master`, always bring Christian's main checkout, `C:/Users/cbart/IdeaProjects/rsps/luna`, up to date with it, so that the next run there has the new code:

```bash
git -C C:/Users/cbart/IdeaProjects/rsps/luna status -sb
git -C C:/Users/cbart/IdeaProjects/rsps/luna pull --ff-only --autostash origin master
```

* `--autostash` keeps local edits that are not committed. Check with `git status` afterwards that they are still there. If they conflict with the pull, git keeps them in `git stash`: do not drop that entry, and tell Christian.
* If the checkout is not on `master` or has commits of its own, leave it alone and tell Christian. Never reset or clean it.

Keep compiled worktrees for the next task, because the first compile in a new one takes about 9 minutes. A worktree that nobody uses is locked with the reason `free since <date>`. Before you make a new one, look for a free one and take it:

```bash
git -C C:/Users/cbart/IdeaProjects/rsps/luna worktree list -v              # "locked: free since ..." may be taken
git -C C:/Users/cbart/IdeaProjects/rsps/luna worktree unlock <worktree>    # fails if another agent was faster: take another one
git -C <worktree> fetch origin
git -C <worktree> switch --detach origin/master
```

Once the work is on `master` and the main checkout has it, free the worktree yourself, without asking, instead of removing it:

```bash
git -C <worktree> status --short                                           # nothing may be listed
git -C <worktree> merge-base --is-ancestor HEAD origin/master && echo merged
git -C <worktree> switch --detach origin/master
git -C C:/Users/cbart/IdeaProjects/rsps/luna worktree lock --reason "free since <date>" <worktree>
```

* Free only the worktree of your own task. One that is not locked as free belongs to another agent, also when it looks finished.
* If something in it is not committed, or its last commit is not on `master`, do not free it and tell Christian.
* Stop servers and clients that you started from it, and delete the players, bots and logs of your own tests under `data/`. Leave `build/`, `.gradle/` and `data/game/cache` as they are.
* Remove a worktree only when Christian asks for it, and never with `--force`.

### Project board

Issues for this repo and its sibling are tracked on the GitHub project "Luna" (https://github.com/users/cbartram/projects/3, columns Backlog, Ready, In progress, In review, Done). When reading and implementing issues from it, move each card across the board as the work goes:

* When you start an issue, move its card to **In progress**.
* When it is implemented and verified (compiled, tested), move it to **In review**, even if Christian has not committed it yet.
* Leave the move to **Done** to Christian.
* Mention the moves in your final message.

```bash
# list cards with their item ids and status
gh project item-list 3 --owner cbartram --format json --limit 200 \
  --jq '.items[] | "\(.id) | \(.status) | \(.content.repository)#\(.content.number) | \(.title)"'
# move one card: pass its item id and the option id of the new column
gh project item-edit --project-id PVT_kwHOAB5NJc4BvfG1 --field-id PVTSSF_lAHOAB5NJc4BvfG1zhtfIZI \
  --id <item id> --single-select-option-id <option id>
```

Status option ids: Backlog `f75ad846`, Ready `61e4505c`, In progress `47fc9ee4`, In review `df73e18b`, Done `98236657`