import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat
import java.util.Properties
import java.util.zip.ZipFile

// The game cache is not in the repository. installCache puts the one that cache.properties names in data/game/cache, so
// a fresh clone can run the server and its tests without a manual download, and replaces it when cache.properties names
// another version. To install your own, pass -PcacheZip=path/to/cache.zip, or -PcacheUrl=... together with
// -PcacheSha256=... for another download. Your own cache stays until you delete data/game/cache or pass another one.
val installCache = tasks.register("installCache") {
    group = "luna"
    description = "Installs the game cache of cache.properties into data/game/cache."

    val projectDirectory = layout.projectDirectory.asFile
    val pinned = Properties().apply { projectDirectory.resolve("cache.properties").reader().use { load(it) } }
    val pinnedVersion = "${pinned.getProperty("revision")}-${pinned.getProperty("version")}"
    val pinnedSha256 = pinned.getProperty("sha256").lowercase()
    val stores = listOf("main_file_cache.dat") + (0..4).map { "main_file_cache.idx$it" }

    val cacheDirectory = projectDirectory.toPath().resolve("data/game/cache")
    // Names the installed cache. A cache without this file was put there by hand.
    val installedFile = cacheDirectory.resolve("cache.properties")
    val customVersion = "custom"
    val workDirectory = layout.buildDirectory.dir("tmp/installCache")
    val localZip = providers.gradleProperty("cacheZip")
    val customUrl = providers.gradleProperty("cacheUrl")
    val customSha256 = providers.gradleProperty("cacheSha256")
    val offline = gradle.startParameter.isOffline
    if (customUrl.isPresent != customSha256.isPresent) {
        throw GradleException("Pass -PcacheUrl and -PcacheSha256 together.")
    }

    fun sha256(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    fun suppliedZip(): Path {
        val file = File(localZip.get())
        return (if (file.isAbsolute) file else projectDirectory.resolve(localZip.get())).toPath()
    }

    doNotTrackState("The task compares the installed cache with the wanted one itself.")
    onlyIf("data/game/cache does not have the wanted cache") {
        val installed = Properties()
        if (Files.isRegularFile(installedFile)) {
            Files.newBufferedReader(installedFile).use { installed.load(it) }
        }
        val version = installed.getProperty("version")
        when {
            stores.any { !Files.isRegularFile(cacheDirectory.resolve(it)) } -> true
            localZip.isPresent ->
                !Files.isRegularFile(suppliedZip()) || installed.getProperty("sha256") != sha256(suppliedZip())
            customSha256.isPresent -> installed.getProperty("sha256") != customSha256.get().lowercase()
            version == null || version == customVersion -> {
                logger.lifecycle(
                    "data/game/cache keeps a cache of your own. Delete that folder to get version {}.", pinnedVersion
                )
                false
            }
            else -> installed.getProperty("sha256") != pinnedSha256
        }
    }

    doLast {
        val work = Files.createDirectories(workDirectory.get().asFile.toPath())
        val archive: Path
        val actual: String
        if (localZip.isPresent) {
            archive = suppliedZip()
            if (!Files.isRegularFile(archive)) {
                throw GradleException("-PcacheZip does not point to a file: $archive")
            }
            actual = sha256(archive)
        } else {
            val url = customUrl.getOrElse(pinned.getProperty("url"))
            val expected = customSha256.getOrElse(pinnedSha256).lowercase()
            if (offline) {
                throw GradleException(
                    "The game cache is missing or outdated and Gradle is offline. Run once without --offline, " +
                            "or pass -PcacheZip=path/to/cache.zip."
                )
            }

            archive = work.resolve("cache.zip")
            Files.deleteIfExists(archive)
            logger.lifecycle("Downloading the game cache from {}", url)
            try {
                val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(10)).GET().build()
                val client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(30))
                    .build()
                val status = try {
                    client.send(request, HttpResponse.BodyHandlers.ofFile(archive)).statusCode()
                } finally {
                    // The client is only closeable from Java 21 on, and this script should still compile on 17.
                    (client as? AutoCloseable)?.close()
                }
                if (status == 404 && !customUrl.isPresent) {
                    throw IOException("version $pinnedVersion is not published, see docs/CACHE.md")
                }
                if (status != 200) {
                    throw IOException("the server answered with status $status")
                }
            } catch (failure: Exception) {
                Files.deleteIfExists(archive)
                if (failure is InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                throw GradleException(
                    "Could not download the game cache from $url (${failure.message}). Check your " +
                            "connection, or download a cache yourself and pass -PcacheZip=path/to/cache.zip.",
                    failure
                )
            }

            actual = sha256(archive)
            if (actual != expected) {
                Files.deleteIfExists(archive)
                throw GradleException("The downloaded cache has SHA-256 $actual, expected $expected.")
            }
        }

        // Stores are matched by file name, so an archive that wraps them in a folder works too.
        val staging = Files.createDirectories(work.resolve("stores"))
        val found = mutableSetOf<String>()
        ZipFile(archive.toFile()).use { zip ->
            for (entry in zip.entries()) {
                val name = entry.name.replace('\\', '/').substringAfterLast('/')
                if (entry.isDirectory || name !in stores) {
                    continue
                }
                if (!found.add(name)) {
                    throw GradleException("The cache ZIP holds more than one $name.")
                }
                zip.getInputStream(entry).use { input ->
                    Files.copy(input, staging.resolve(name), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        val missing = stores - found
        if (missing.isNotEmpty()) {
            throw GradleException("The cache ZIP is missing ${missing.joinToString()}.")
        }

        // The name goes last, so that an interrupted run does not leave a mix of two caches that looks complete.
        Files.createDirectories(cacheDirectory)
        Files.deleteIfExists(installedFile)
        Files.deleteIfExists(cacheDirectory.resolve(stores.last()))
        for (store in stores) {
            Files.move(staging.resolve(store), cacheDirectory.resolve(store), StandardCopyOption.REPLACE_EXISTING)
        }
        val version = if (actual == pinnedSha256) pinnedVersion else customVersion
        Files.writeString(installedFile, "version=$version\nsha256=$actual\n")
        if (!localZip.isPresent) {
            Files.deleteIfExists(archive)
        }
        logger.lifecycle("Installed the game cache {} in {}", version, cacheDirectory)
    }
}

// Everything that starts the server or reads world data needs the cache in place first.
tasks.named { it in setOf("run", "test", "renderWebWalkMap", "renderDashboardMap", "checkDungeons") || it.startsWith("checkAreaRoutes") }.configureEach {
    dependsOn(installCache)
}
