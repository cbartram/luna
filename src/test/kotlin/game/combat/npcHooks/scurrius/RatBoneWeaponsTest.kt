package game.combat.npcHooks.scurrius

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import engine.bot.gear.BotGearSelector
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks which monsters the rat bone weapons work against, their numbers, and the runes that the staff takes.
 *
 * @author cbartram
 */
class RatBoneWeaponsTest {

    companion object {

        private const val CHAOS = 562

        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var bot: Bot
    private lateinit var equipment: Equipment
    private val messages = mutableListOf<String>()

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinitionFileParser().run()
        bot = InventoryProductionFixtures.bot()
        equipment = Equipment(bot)
        `when`(bot.equipment).thenReturn(equipment)
        doAnswer { messages += it.getArgument<Any>(0).toString(); null }.`when`(bot).sendMessage(any())
        bot.inventory[0] = Item(CHAOS, 10)
    }

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    private fun wieldStaff(runes: Int) {
        equipment.set(Equipment.WEAPON, ChargedWeapons.load(Item(RatBoneWeapons.STAFF), CHAOS, runes).weapon)
    }

    private fun runesInside() = ChargedWeapons.contents(equipment[Equipment.WEAPON]).sumOf { it.amount }

    private fun damage(accurate: Boolean): CombatDamage =
        mock(CombatDamage::class.java).also { `when`(it.isAccurate).thenReturn(accurate) }

    private fun cast(): CombatAttack<Player> = RatBoneWeapons.attack(bot, npc(Scurrius.RAT))!!

    @Test
    fun aCastTakesOneChargeWhetherItHitsOrNot() {
        wieldStaff(5)
        val hit = damage(true)
        assertSame(hit, cast().onAttack(hit))
        assertEquals(4, runesInside())
        val miss = damage(false)
        assertSame(miss, cast().onAttack(miss))
        assertEquals(3, runesInside())
        assertEquals(Item(CHAOS, 10), bot.inventory[0])
        assertEquals(emptyList<String>(), messages)
    }

    @Test
    fun theLastChargeLeavesAPlainStaff() {
        wieldStaff(1)
        assertNotNull(cast().onAttack(damage(true)))
        val staff = equipment[Equipment.WEAPON]!!
        assertEquals(Item(RatBoneWeapons.STAFF), staff)
        assertFalse(staff.isDynamic)
        assertEquals(listOf("Your Bone staff has run out of chaos runes."), messages)
    }

    @Test
    fun anEmptyStaffDoesNotAttack() {
        equipment.set(Equipment.WEAPON, Item(RatBoneWeapons.STAFF))
        assertNull(cast().onAttack(damage(true)))
        assertEquals(Item(CHAOS, 10), bot.inventory[0])
        assertEquals(listOf("Your Bone staff needs chaos runes to attack."), messages)
    }

    @Test
    fun aSpellOfTheirOwnTakesNoCharge() {
        wieldStaff(5)
        `when`(bot.combat.magic.isCasting).thenReturn(true)
        assertNull(RatBoneWeapons.attack(bot, npc(Scurrius.RAT)))
        assertEquals(5, runesInside())
    }

    /**
     * A recipe that takes the staff would take it with whatever is inside.
     */
    @Test
    fun noRecipeTakesTheStaff() {
        assertTrue(RatBoneWeapons.Recipe.values().none {
            it.base == RatBoneWeapons.STAFF || it.tool == RatBoneWeapons.STAFF
        })
    }

    private fun npc(id: Int): Npc = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }

    @Test
    fun scurriusAndEveryRatCount() {
        assertTrue(RatBoneWeapons.isRat(npc(Scurrius.ID)))
        assertTrue(RatBoneWeapons.isRat(npc(Scurrius.RAT)))
        assertTrue(RatBoneWeapons.isRat(npc(47)))
        assertFalse(RatBoneWeapons.isRat(npc(100)))
        assertFalse(RatBoneWeapons.isRat(mock(Player::class.java)))
    }

    @Test
    fun staffHitsWithTheMagicLevel() {
        assertEquals(21, RatBoneWeapons.staffMaxHit(50))
        assertEquals(38, RatBoneWeapons.staffMaxHit(99))
    }

    /**
     * Bots would want them, because they look better than what bots can buy.
     */
    @Test
    fun botsLeaveThemAlone() {
        assertTrue(RatBoneWeapons.WEAPONS.all { EquipmentDefinition.ALL.get(it).isPresent })
        assertEquals(emptySet<Int>(), BotGearSelector.ALL_GEAR_IDS.value.keys intersect RatBoneWeapons.WEAPONS)
    }

    /**
     * Saves of players hold the numbers, which follow from the order of the list that the cache is built from.
     */
    @Test
    fun numbersFollowTheListOfTheImporter() {
        val listed = Files.readAllLines(Path.of("data", "tools", "maps", "items.txt")).filter { it.isNotBlank() && it[0] != '#' }
        val first = ItemDefinition.SIZE - listed.size
        assertEquals(7956, first)
        val numbers = listed.withIndex().associate { (at, line) -> line.substringAfter("# ") to first + at }
        assertEquals(mapOf("Bone mace" to RatBoneWeapons.MACE, "Bone shortbow" to RatBoneWeapons.SHORTBOW,
                           "Bone staff" to RatBoneWeapons.STAFF, "Scurrius' spine" to RatBoneWeapons.SPINE), numbers)
    }
}
