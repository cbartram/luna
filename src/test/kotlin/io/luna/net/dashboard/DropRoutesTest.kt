package io.luna.net.dashboard

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTableHandler
import io.luna.game.model.def.NpcDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

/**
 * The route of the dashboard about what monsters drop.
 *
 * @author cbartram
 */
class DropRoutesTest {

    companion object {

        /** The last NPC of the game, which has no drop table of its own. */
        private const val NPC = NpcDefinition.SIZE - 1
        private const val BONES = 526

        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initialize()
            if (DropTableHandler.getDropTable(NPC) == null) {
                DropTableHandler.createNpc(NPC) { table { BONES x 2 chance 1.0 } }
            }
        }
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var dashboard: DashboardFixture

    @BeforeEach
    fun dashboard() {
        dashboard = DashboardFixture(folder.resolve("history"))
    }

    @Test
    fun needsASession() {
        assertEquals(401, dashboard.connect().get("/api/drops").status())
    }

    @Test
    fun answersWithWhatTheServerRollsOn() {
        val browser = dashboard.connect()
        browser.get("/api/drops", "Authorization", "Bearer " + DashboardFixture.TOKEN)
        dashboard.tick()
        browser.server.runPendingTasks()
        val answer = browser.answer()
        assertEquals(200, answer.status())
        val json = answer.json()
        val form = json.getAsJsonArray("monsters").map { it.asJsonObject }
            .flatMap { it.getAsJsonArray("forms") }.map { it.asJsonObject }
            .single { found -> found.getAsJsonArray("npcs").any { it.asInt == NPC } }
        val drop = form.getAsJsonArray("drops").single().asJsonObject
        assertEquals("""{"item":$BONES,"min":2,"max":2,"chance":1.0,"roll":0}""", drop.toString())
        assertEquals("""{"name":"Bones"}""", json.getAsJsonObject("items")[BONES.toString()].toString())
    }
}
