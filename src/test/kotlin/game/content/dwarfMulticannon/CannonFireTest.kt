package game.content.dwarfMulticannon

import api.bot.script.InventoryProductionFixtures
import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import game.content.dwarfMulticannon.DwarfMulticannon.CANNONBALL
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ObjectClickEvent.ObjectFirstClickEvent
import io.luna.game.model.Position
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks "Fire" on a finished cannon, as `cannonHandler.kts` registers it.
 *
 * @author cbartram
 */
class CannonFireTest {

    companion object {

        private const val OWNER = "cannon fire test"
        private const val ALREADY_FIRING = "Your cannon is already firing."
        private const val OUT_OF_AMMO = "Your cannon is out of ammo!"

        private lateinit var fire: EventMatcherListener<ObjectFirstClickEvent>

        /**
         * Loads the script, keeps its "Fire" handler and takes everything it registered away again.
         */
        @JvmStatic
        @BeforeAll
        @Suppress("UNCHECKED_CAST")
        fun loadScript() {
            InventoryProductionFixtures.initialize()
            val field = Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            fun actions(matcher: Matcher<*, *>) = field.get(matcher) as Multimap<Any, EventMatcherListener<*>>
            val firstMatcher = scriptMatchers.size
            val firstListener = scriptListeners.size
            try {
                Class.forName("game.content.dwarfMulticannon.CannonHandler").getConstructor(Array<String>::class.java)
                    .newInstance(emptyArray<String>() as Any)
                val added = scriptMatchers.drop(firstMatcher).toSet()
                fire = actions(Matcher.get<ObjectFirstClickEvent, Int>())[CannonStage.FURNACE.objectId]
                    .single { it in added } as EventMatcherListener<ObjectFirstClickEvent>
            } finally {
                val added = scriptMatchers.drop(firstMatcher).toSet()
                Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
                scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
                scriptListeners.subList(firstListener, scriptListeners.size).clear()
            }
        }
    }

    private val cannon = Cannon(OWNER, Position(3200, 3200)).also {
        it.build(CannonStage.FURNACE)
        Cannon.ALL[OWNER] = it
    }

    private val player = carrier(Player::class.java, OWNER)

    @AfterEach
    fun removeCannon() {
        Cannon.ALL.remove(OWNER)
    }

    private fun <T : Player> carrier(type: Class<T>, name: String): T {
        val plr = mock(type, RETURNS_DEEP_STUBS)
        val inventory = Inventory(plr).also { it.setListeners() }
        `when`(plr.username).thenReturn(name)
        `when`(plr.inventory).thenReturn(inventory)
        return plr
    }

    private fun Player.carry(cannonballs: Int) = inventory.add(Item(CANNONBALL, cannonballs))

    private fun Player.cannonballs() = inventory.computeAmountForId(CANNONBALL)

    private fun Player.clickFire() = fire.apply(ObjectFirstClickEvent(this, cannon.obj))

    @Test
    fun fireLoadsAnEmptyCannonAndStartsIt() {
        player.carry(100)
        player.clickFire()
        assertEquals(30, cannon.ammo)
        assertEquals(70, player.cannonballs())
        assertTrue(cannon.firing)
        verify(player).sendMessage("You load the cannon with 30 cannonballs.")
        verify(player, never()).sendMessage(OUT_OF_AMMO)
    }

    @Test
    fun fireLoadsTheLastFewCannonballs() {
        player.carry(7)
        player.clickFire()
        assertEquals(7, cannon.ammo)
        assertEquals(0, player.cannonballs())
        assertTrue(cannon.firing)
    }

    @Test
    fun fireTopsUpACannonThatIsFiring() {
        player.carry(10)
        player.clickFire()
        player.carry(50)
        player.clickFire()
        assertEquals(30, cannon.ammo)
        assertEquals(30, player.cannonballs())
        assertTrue(cannon.firing)
        verify(player, never()).sendMessage(ALREADY_FIRING)
    }

    @Test
    fun aFullCannonThatIsFiringTakesNothing() {
        player.carry(40)
        player.clickFire()
        player.clickFire()
        assertEquals(30, cannon.ammo)
        assertEquals(10, player.cannonballs())
        verify(player).sendMessage(ALREADY_FIRING)
    }

    @Test
    fun anEmptyCannonStaysOffWithoutCannonballs() {
        player.clickFire()
        assertFalse(cannon.firing)
        verify(player).sendMessage(OUT_OF_AMMO)
    }

    @Test
    fun theCannonOfAnotherPlayerTakesNothing() {
        val stranger = carrier(Player::class.java, "cannon fire stranger")
        stranger.carry(30)
        stranger.clickFire()
        assertEquals(0, cannon.ammo)
        assertEquals(30, stranger.cannonballs())
        assertFalse(cannon.firing)
        verify(stranger).sendMessage("That isn't your cannon!")
    }

    /**
     * The server keeps the account of a connected person in a [Bot] as well.
     */
    private fun account(bot: Boolean, automated: Boolean) = carrier(Bot::class.java, OWNER).also {
        `when`(it.isBot).thenReturn(bot)
        `when`(it.isConnectedPlayer).thenReturn(!bot)
        `when`(it.isAutomationActive).thenReturn(automated)
    }

    @Test
    fun fireLoadsForAConnectedPerson() {
        val person = account(bot = false, automated = false)
        person.carry(45)
        person.clickFire()
        assertEquals(30, cannon.ammo)
        assertEquals(15, person.cannonballs())
        assertTrue(cannon.firing)
    }

    @Test
    fun scriptsThatPlayForAPersonKeepTheirCannonballs() {
        val person = account(bot = false, automated = true)
        person.carry(30)
        person.clickFire()
        assertEquals(0, cannon.ammo)
        assertEquals(30, person.cannonballs())
    }

    @Test
    fun botsKeepTheirCannonballsWhenTheyClickFire() {
        val bot = account(bot = true, automated = false)
        bot.carry(30)
        bot.clickFire()
        assertEquals(0, cannon.ammo)
        assertEquals(30, bot.cannonballs())
        assertFalse(cannon.firing)
    }
}
