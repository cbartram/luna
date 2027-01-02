package game.item.consumable

import api.bot.script.InventoryProductionFixtures
import engine.exchange.ExchangeOfferDetail
import game.content.castleWars.CastleWarsGame
import game.item.consumable.food.BlightedFood
import game.player.item.consume.food.Food
import game.skill.magic.Magic
import io.luna.game.model.Position
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.varp.PersistentVarp
import io.luna.game.model.mob.varp.Varp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests where the blighted supplies work and how much the food heals.
 *
 * @author cbartram
 */
class BlightedItemsTest {

    companion object {
        private val FEROX = Position(3130, 3630)

        @JvmStatic
        @BeforeAll
        fun definitions() {
            InventoryProductionFixtures.initializeCombat()
            if (VarpDefinition.ALL.get(BlightedItems.WORKS_HERE_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(BlightedItems.WORKS_HERE_VARP, 0))
            }
        }
    }

    private fun player(level: Int, max: Int): Player = mock(Player::class.java, RETURNS_DEEP_STUBS).also {
        val hitpoints = mock(Skill::class.java)
        `when`(hitpoints.level).thenReturn(level)
        `when`(hitpoints.staticLevel).thenReturn(max)
        `when`(it.skill(Skill.HITPOINTS)).thenReturn(hitpoints)
    }

    @Test
    fun `they work in the places beside the Wilderness and nowhere else`() {
        assertTrue(BlightedItems.worksAt(Position(3130, 3630)), "Ferox Enclave")
        assertTrue(BlightedItems.worksAt(Position(2539, 4712)), "Mage Arena bank")
        assertTrue(BlightedItems.worksAt(Position(2400, 3100)), "Castle Wars")
        assertFalse(BlightedItems.worksAt(Position(3222, 3218)), "Lumbridge")
        assertFalse(BlightedItems.worksAt(Position(3093, 3493)), "Edgeville bank")
    }

    private fun caster(position: Position, rights: PlayerRights = PlayerRights.PLAYER): Player =
        InventoryProductionFixtures.bot().also { bot ->
            val magic = mock(Skill::class.java)
            `when`(magic.level).thenReturn(99)
            `when`(magic.staticLevel).thenReturn(99)
            `when`(bot.skill(Skill.MAGIC)).thenReturn(magic)
            `when`(bot.asPlr()).thenReturn(bot)
            `when`(bot.spellbook).thenReturn(Spellbook.ANCIENT)
            `when`(bot.position).thenReturn(position)
            `when`(bot.rights).thenReturn(rights)
            `when`(bot.isBot).thenReturn(rights == PlayerRights.PLAYER)
            check(bot.inventory.add(Item(BlightedItems.ICE_SACK, 5)))
        }

    private fun cost(plr: Player, spell: CombatSpell) =
        Magic.checkRequirements(plr, CombatSpellDefinition.getSpells().getValue(spell))

    @Test
    fun `one sack pays for all runes of an ice spell`() {
        val caster = caster(FEROX)
        for (spell in listOf(CombatSpell.ICE_RUSH, CombatSpell.ICE_BURST, CombatSpell.ICE_BLITZ, CombatSpell.ICE_BARRAGE)) {
            assertEquals(listOf(Item(BlightedItems.ICE_SACK)), cost(caster, spell), spell.name)
        }
        assertNull(cost(caster, CombatSpell.BLOOD_BARRAGE))
    }

    @Test
    fun `the entangle and teleport sacks pay for their own spells`() {
        val caster = caster(FEROX)
        `when`(caster.spellbook).thenReturn(Spellbook.REGULAR)
        check(caster.inventory.add(Item(BlightedItems.ENTANGLE_SACK)))
        check(caster.inventory.add(Item(BlightedItems.TELEPORT_SACK)))
        for (spell in listOf(CombatSpell.BIND, CombatSpell.SNARE, CombatSpell.ENTANGLE)) {
            assertEquals(listOf(Item(BlightedItems.ENTANGLE_SACK)), cost(caster, spell), spell.name)
        }
        assertEquals(listOf(Item(BlightedItems.TELEPORT_SACK)), cost(caster, CombatSpell.TELEBLOCK))
    }

    @Test
    fun `a sack is worth nothing elsewhere`() {
        assertNull(cost(caster(Position(3222, 3218)), CombatSpell.ICE_BARRAGE))
    }

    @Test
    fun `an administrator casts for free and keeps the sack`() {
        assertEquals(emptyList<Item>(), cost(caster(FEROX, PlayerRights.ADMINISTRATOR), CombatSpell.ICE_BARRAGE))
    }

    @Test
    fun `the client hears where the supplies work, once for every change`() {
        val known = HashMap<Int, Int>()
        val sent = ArrayList<Int>()
        val plr = mock(Player::class.java)
        `when`(plr.asPlr()).thenReturn(plr)
        `when`(plr.cachedVarps).thenReturn(known)
        `when`(plr.attributes()).thenReturn(AttributeMap())
        doAnswer { call ->
            val varp = call.getArgument<Varp>(0)
            assertEquals(BlightedItems.WORKS_HERE_VARP, varp.id)
            known[varp.id] = varp.value
            sent.add(varp.value)
        }.`when`(plr).sendVarp(any(Varp::class.java))

        val lumbridge = Position(3222, 3218)
        for (position in listOf(lumbridge, lumbridge, FEROX, FEROX, lumbridge)) {
            `when`(plr.position).thenReturn(position)
            BlightedItems.showWhetherTheyWork(plr)
        }
        assertEquals(listOf(0, 1, 0), sent)
    }

    @Test
    fun `the varp of the supplies is not used for anything else`() {
        assertNotEquals(ExchangeOfferDetail.ITEM_SEARCH_VARP, BlightedItems.WORKS_HERE_VARP)
        assertFalse(BlightedItems.WORKS_HERE_VARP in PersistentVarp.ALL)
    }

    @Test
    fun `the sack may be taken into Castle Wars, like runes`() {
        assertTrue(CastleWarsGame.allowed(Item(BlightedItems.ICE_SACK)))
    }

    @Test
    fun `the anglerfish heals by the level`() {
        val expected = mapOf(10 to 3, 20 to 4, 25 to 6, 30 to 7, 40 to 8, 50 to 11, 60 to 12, 70 to 13, 75 to 15,
            80 to 16, 90 to 17, 93 to 22, 99 to 22)
        assertEquals(expected, expected.mapValues { (level, _) -> BlightedFood.ANGLERFISH.heal(level) })
    }

    @Test
    fun `only the anglerfish heals above the level, and not in a fight between players`() {
        assertEquals(121, BlightedFood.ANGLERFISH.healed(player(99, 99), fighting = false))
        assertEquals(121, BlightedFood.ANGLERFISH.healed(player(121, 99), fighting = false))
        assertEquals(99, BlightedFood.ANGLERFISH.healed(player(90, 99), fighting = true))
        assertEquals(110, BlightedFood.ANGLERFISH.healed(player(110, 99), fighting = true))
        assertEquals(99, BlightedFood.MANTA_RAY.healed(player(90, 99), fighting = false))
        assertEquals(68, BlightedFood.KARAMBWAN.healed(player(50, 99), fighting = false))
    }

    @Test
    fun `bots do not see the blighted food as food`() {
        assertEquals(emptyList<Int>(), BlightedFood.entries.map { it.id }.filter { it in Food.ID_TO_FOOD })
    }
}
