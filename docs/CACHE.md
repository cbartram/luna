# The game cache

The cache is the game's data: maps, models, animations, sprites, sounds, and the definitions of every item, NPC and
object. It is not in either repository, because it is large and binary. Both builds download the same published copy.

## Who needs it

| | What it takes from the cache | Where the cache is |
| --- | --- | --- |
| Server | Definitions, and the map, so that it knows what can be walked on and where doors and trees stand. It also draws the dashboard's map and item icons from it | `data/game/cache`. The Docker image has a copy inside |
| Client | Everything it draws and plays | Packed into the client's jar, and unpacked into `luna/cache` in the home folder at the start |

**Both need the same version.** They never exchange cache files and do not compare versions when a player logs in, so a
mismatch gives no error. The player sees another map than the one the server walks on, NPCs look wrong, and a client that
meets an animation it does not have loses the connection.

The newer Old School cache in `luna/osrs-cache` is something else. It is optional, only the client reads it, and it only
changes how things look.

## Versions

A cache is named after two numbers, such as `luna-cache-243-1.0.0.zip`:

* `243` is the revision of the Old School game that the newer areas, NPCs and animations come from. Everything else is
  the original cache of revision 377, whose format both sides read.
* `1.0.0` is the version of our cache. It goes up with every change:

| Part | When it goes up | Who goes first |
| --- | --- | --- |
| First | Numbers that already exist change, or something is taken away | Client and server together |
| Second | Something is added, and all existing numbers stay | The client, then the server |
| Third | Something that exists is corrected, with the same numbers | Either |

`cache.properties` in the root of the repository names the version in use, with its SHA-256 and its download. It is the
only place to change. `luna-client` has a copy of the same file, and its CI warns while the two differ. The build
compares the SHA-256 after every download, so a version always means exactly one file.

`data/game/cache/cache.properties` says which version is installed in a checkout or a container.

Version `243-1.0.0` was published before versions had names, so its download is still named after its SHA-256.

## In a checkout

`./gradlew run` and `./gradlew test` install the version of `cache.properties`, and replace an older one after a pull. To
try a cache of your own:

```bash
./gradlew installCache -PcacheZip=path/to/cache.zip
```

It stays until you delete `data/game/cache`. A cache from before versions existed has no `cache.properties` beside it and
counts as your own too, so delete that folder once. Give the client the same file with `./gradlew run -PcacheZip=...`.

## Publishing a new version

You need Python 3.8 to 3.13. Change what the importer adds first, see [its README](../data/tools/maps/README.md).
From version 4.1.0 on, the build adds the object that marks the grave of a player.
From version 4.3.0 on, the build also packs the new screens and sprites, see
[the interface packer](../data/tools/interfaces/README.md), and adds the options of the Grand Exchange.
From version 4.0.1 on, weapons that hold charges, such as the Bone staff, have the options "Check" and "Uncharge".
From version 15.0.0 on, the Crossbow and the Phoenix crossbow have their Old School look, which the animations of
crossbows need.
From version 16.0.0 on, the cache also has the newer sounds of `data/tools/maps/sounds.txt`.
From version 16.1.0 on, the cache has Krystilia, the three Wilderness weapons of the revenants and revenant ether.
From version 16.2.0 on, the cache has Lieve McCracken, the trident of the seas, the abyssal tentacle and the piles of
bones that can be rummaged in the Ancient Cavern.
From version 16.4.0 on, stacks of newer items show how large they are, such as five pieces for five Revenant ether.
From version 16.5.0 on, the cache has the defenders of the Warriors' Guild.
From version 16.6.0 on, the cache has the Chaos Fanatic and the first two shards of both wards.
From version 17.0.0 on, the cache has Vet'ion, Calvar'ion, Artio and Spindel with their dens, and the Voidwaker.
From version 18.0.0 on, the cache has Callisto, the ursine chainmace and the webweaver bow.
From version 19.0.0 on, the cache has Venenatis with her spiderlings and the special attack of the webweaver bow.
From version 20.0.0 on, the cache has the monsters of the Wilderness Slayer Cave, the ancient artefacts, two more blighted
sacks, two bolt tips, the Ecumenical key and the rune armour of Bandos. A power cut tore the upload of 20.0.0, so use
20.0.1, which has the same content.
From version 21.0.0 on, the cache has Bryophyta and her growthlings, her open chest, the mossy key and Bryophyta's staff.
From version 22.0.0 on, the cache has Obor with his open chest, the giant key and the hill giant club.

1. Build it: `python -I data/tools/maps/release.py 1.1.0`. This downloads the two source caches once, runs the importer,
   and the packer, and writes `build/luna-cache-243-1.1.0.zip`, `cache.properties` and the number files in
   `data/game/world`. To take the
   newer areas from another Old School cache, change `openrs2` and `revision` in `cache.properties` before.
2. Try it: `./gradlew test -PcacheZip=build/luna-cache-243-1.1.0.zip`, and run `clientTest` in `luna-client` with the
   same zip.
3. Commit, but do not push `master` yet. Push a tag instead:

   ```bash
   git tag cache-243-1.1.0
   git push origin cache-243-1.1.0
   ```

   The workflow **Cache** builds the zip again from the public downloads, stops unless it is the file that
   `cache.properties` names, and uploads it. It does not run the server's tests, so step 2 has to be green before the
   tag. Nothing is deployed.
4. Copy `cache.properties` to `luna-client`, push it, and give players the new client.
5. Push `master` of this repository. That deploys the server with the new cache.

A published version is never replaced or deleted, because older commits name it. If something is wrong with it, publish
the next one.

The workflow uploads with the secrets `SEAWEED_ACCESS_KEY` and `SEAWEED_SECRET_KEY` of the `homelab` environment.
