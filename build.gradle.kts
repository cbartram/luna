import org.gradle.kotlin.dsl.invoke
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAKeyGenParameterSpec

plugins {
    val kotlinVersion = "1.9.25"

    java
    application
    idea
    id("org.jetbrains.kotlin.jvm") version kotlinVersion
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    annotationProcessor("org.apache.logging.log4j:log4j-core:2.26.1")
    implementation("org.apache.logging.log4j:log4j-core:2.26.1")
    implementation("org.apache.logging.log4j:log4j-api:2.26.1")
    implementation("org.slf4j:slf4j-nop:2.0.16")
    implementation("com.lmax:disruptor:4.0.0")
    // Includes the HTTP/WebSocket parser and resource-limit fixes used by the optional browser listener.
    implementation("io.netty:netty-all:4.1.142.Final")
    implementation("com.google.guava:guava:33.4.8-jre")
    implementation("org.mindrot:jbcrypt:0.4")
    implementation("io.github.classgraph:classgraph:4.8.179")
    implementation("org.jetbrains.kotlin:kotlin-script-runtime:1.9.25") {
        exclude(group = "com.google.guava", module = "guava")
    }
    implementation(kotlin("reflect"))
    implementation(kotlin("scripting-common"))
    implementation(platform("org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.8.1"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
    implementation("com.zaxxer:HikariCP:5.1.0")
    implementation("mysql:mysql-connector-java:8.0.33")
    implementation("org.apache.commons:commons-compress:1.27.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
    testImplementation("org.mockito:mockito-core:5.14.2")
    testImplementation("org.junit.jupiter:junit-jupiter-api:5.11.0")
    testImplementation("org.junit.jupiter:junit-jupiter-params:5.11.4")
    testImplementation("org.junit.jupiter:junit-jupiter-engine:5.11.4")
}

group = "luna"
version = "1.0"

application {
    mainClass = "io.luna.Luna"
}

// Adds installCache, which downloads the revision 377 cache the first time the server runs.
apply(from = "gradle/cache.gradle.kts")

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21

    sourceSets {
        main {
            java.srcDirs("src/main/java")
        }
        test {
            java.srcDirs("src/test/java")
        }
    }
}

kotlin {
    sourceSets {
        main {
            kotlin.setSrcDirs(emptyList<Any>())
            kotlin.srcDirs(
                "src/main/java",
                "src/main/kotlin/api",
                "src/main/kotlin/engine",
                "src/main/kotlin/game"
            )
        }
    }
}

tasks.withType<JavaCompile> {
    options.compilerArgs = MutableList(1) { "-Xlint:unchecked" }
    options.encoding = "UTF-8"
}

tasks.withType<KotlinCompile>().all {
    // Allow game scripts (.kts) to compile from the configured source directories.
    kotlinOptions.freeCompilerArgs = MutableList(1) { "-Xallow-any-scripts-in-source-roots" }
    kotlinOptions.jvmTarget = "21"
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    // Decoding the cache's map data, which some tests do, needs more than the default heap.
    maxHeapSize = "4g"
    // -PtestForks=1 shows a test that leaks memory, which several processes can hide.
    maxParallelForks = providers.gradleProperty("testForks").map { it.toInt() }.getOrElse(3)
    // -Dexchange.longTests=true runs the Grand Exchange's crash and random tests in full.
    System.getProperty("exchange.longTests")?.let { systemProperty("exchange.longTests", it) }
    // The fights between bots load the whole server, which works only once per process: see pkFights.
    filter { excludeTestsMatching("game.bot.scripts.combat.arena.*") }
}

// Fights between bots with the real combat code, without a network and faster than real time. pkFights tests what bots do
// in a fight. pkBench measures who beats whom: -PpkFights=1000 plays that many for each pair of skills in each bracket.
fun Test.playFights(pattern: String) {
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("game.bot.scripts.combat.arena.$pattern") }
    // Development mode refills special attack energy every few ticks.
    environment("LUNA_GAME_RUNTIME_MODE", "PRODUCTION")
    environment("LUNA_BOTS_BASE_ONLINE_COUNT", "0")
    // The loaded world alone takes 1.6 GB. It needs little more than one processor, which leaves the rest of the PC to others.
    maxHeapSize = "3500m"
    jvmArgs("-XX:ActiveProcessorCount=3", "-XX:+UseParallelGC", "-Xmn1200m")
    testLogging.showStandardStreams = true
    outputs.upToDateWhen { false }
}
tasks.register<Test>("pkFights") {
    description = "Tests what bots do in a fight against a player."
    playFights("*")
    filter { excludeTestsMatching("game.bot.scripts.combat.arena.bench.*") }
}
tasks.register<Test>("pkBench") {
    description = "Measures which skill wins how often, with the same levels and gear."
    playFights("bench.*")
    // Each combat bracket is a class of its own, so that two processes can share the work.
    maxParallelForks = 2
    systemProperty("pkBench", providers.gradleProperty("pkFights").getOrElse("200"))
    // Other numbers than those of PkSkillTuning, and only some pairs, such as -PpkTune="RIGHT=0.5,0.6,0.7,0.8" -PpkPairs=ML,MO.
    // -PpkAreas=true makes the better one better in one area at a time, which shows what each of them is worth.
    listOf("pkTune", "pkPairs", "pkAreas").forEach { name -> providers.gradleProperty(name).orNull?.let { systemProperty(name, it) } }
}

tasks.register<JavaExec>("migrateIpAddresses") {
    group = "luna"
    description = "Converts legacy saved IP addresses and IP bans while the configured world is offline."
    mainClass.set("io.luna.IpAddressMigration")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir(providers.gradleProperty("ipMigrationWorldDir").map { file(it) }.getOrElse(projectDir))
    doNotTrackState("The task reads the active world configuration and updates saves in place.")
}

// Generates a separate pair for installation on the server and client. Override the destination with
// -PrsaOutputDir=path; existing keys are never replaced. This task does not compile or start Luna.
tasks.register("rsakeygen") {
    group = "luna"
    description = "Generates rsapriv.json and rsapub.json in build/rsakeygen (or -PrsaOutputDir=path)."
    doNotTrackState("RSA keys must be freshly generated and must never enter the build cache.")
    val outputDirectory = providers.gradleProperty("rsaOutputDir").map { file(it) }
        .getOrElse(layout.buildDirectory.dir("rsakeygen").get().asFile).toPath()

    doLast {
        val privateFile = outputDirectory.resolve("rsapriv.json")
        val publicFile = outputDirectory.resolve("rsapub.json")
        if (listOf(privateFile, publicFile).any { Files.exists(it, LinkOption.NOFOLLOW_LINKS) }) {
            throw GradleException("RSA keys already exist in $outputDirectory. Choose a new -PrsaOutputDir=path.")
        }
        Files.createDirectories(outputDirectory)

        // Retain the old generator's 1024-bit size for the revision 377 login packet.
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(RSAKeyGenParameterSpec(1024, RSAKeyGenParameterSpec.F4))
        val pair = generator.generateKeyPair()
        val privateKey = pair.private as RSAPrivateKey
        val publicKey = pair.public as RSAPublicKey
        fun keyJson(exponent: BigInteger) = """
            {
              "modulus": "${publicKey.modulus}",
              "exponent": "$exponent"
            }
        """.trimIndent() + "\n"

        val privateAttributes = if (Files.getFileStore(outputDirectory).supportsFileAttributeView("posix")) {
            arrayOf(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } else {
            emptyArray()
        }
        Files.createFile(privateFile, *privateAttributes)
        try {
            Files.writeString(privateFile, keyJson(privateKey.privateExponent))
            Files.writeString(publicFile, keyJson(publicKey.publicExponent), StandardOpenOption.CREATE_NEW)
        } catch (failure: Exception) {
            Files.deleteIfExists(privateFile)
            throw failure
        }
        logger.lifecycle("Generated RSA keys in {}", outputDirectory)
        logger.lifecycle("Install rsapriv.json in the server's data/net/rsa directory; use rsapub.json in the client.")
        logger.lifecycle("Keep the private key out of source control and client distributions.")
    }
}

// Draws the bot web-walker's data (everything in data/game/bots/webwalk) over the terrain of the cache and writes it to a
// PNG, to get a quick idea of what the web looks like. Properties, all optional: -Pplane=0, -Pscale=3 (pixels per tile),
// -Pbounds=minX,minY,maxX,maxY (or "auto" to fit the nodes of the plane; the default is the surface of the world) and
// -Pout=build/webwalk/webwalk-map.png. The scale only sizes the terrain, so a small area at a large scale (for instance
// -Pbounds=3190,3180,3260,3250 -Pscale=15) shows the same nodes and edges, just with more room around them.
tasks.register<JavaExec>("renderWebWalkMap") {
    group = "luna"
    description = "Draws the web-walker graph over the world map as a PNG."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "api.bot.webwalk.visualize.WebWalkMapRenderer"
    systemProperty("java.awt.headless", "true")
    for ((property, name) in listOf("plane" to "plane", "scale" to "scale", "bounds" to "bounds", "out" to "out")) {
        project.findProperty(property)?.let { systemProperty("luna.webwalk.map.$name", it.toString()) }
    }
    maxHeapSize = "4g"
}

// Draws the world map that the bot dashboard shows bots on into data/dashboard/map, from the cache. The dashboard works
// without it, on a plain grid. Run it again after switching caches.
tasks.register<JavaExec>("renderDashboardMap") {
    group = "luna"
    description = "Draws the bot dashboard's world map into data/dashboard/map."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "engine.bot.dashboard.DashboardMapRenderer"
    systemProperty("java.awt.headless", "true")
    maxHeapSize = "2g"
}

// Walks through every dungeon on the installed cache, see "Check a dungeon" in data/tools/maps/README.md.
tasks.register<JavaExec>("checkDungeons") {
    group = "luna"
    description = "Checks the floor, ways, spawns and music of every dungeon."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "engine.dungeon.DungeonCheckMainKt"
    maxHeapSize = "2g"
}

// Walks from the 377 map into every newer area and out again. Each part has a process of its own, because definitions
// and scripts can only be loaded once.
val areaRouteParts = (0 until 4).map { part ->
    tasks.register<JavaExec>("checkAreaRoutes$part") {
        classpath = sourceSets["test"].runtimeClasspath
        mainClass = "api.bot.webwalk.NewAreaRoutes"
        args(part)
        maxHeapSize = "2g"
    }
}
tasks.register("checkAreaRoutes") {
    group = "luna"
    description = "Checks that bots can walk into every newer map area and out again."
    dependsOn(areaRouteParts)
}
