package engine.combat.status

import api.bot.script.InventoryProductionFixtures
import api.combat.death.dsl.DeathHookReceiver
import api.combat.death.dsl.PreDeathReceiver
import api.predef.ext.*
import engine.combat.status.StatusAction.Companion.statusEffectData
import engine.combat.status.hooks.PoisonStatusEffect
import engine.combat.status.hooks.PoisonStatusEffect.Companion.POISON_VARP
import engine.combat.status.hooks.PoisonStatusEffect.Companion.VENOM_VALUE
import engine.combat.status.hooks.VenomStatusEffect
import game.player.item.consume.potion.Potion
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.block.Hit.HitType
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.varp.Varp
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Checks the damage of venom, what cures it, who is immune to it, and that it ends with death but not with a logout.
 *
 * @author cbartram
 */
class VenomStatusEffectTest {
    companion object {
        @JvmStatic @BeforeAll fun defineTheVarp() {
            InventoryProductionFixtures.initialize()
            if (VarpDefinition.ALL.get(POISON_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(POISON_VARP, 0))
            }
        }
    }

    private lateinit var player: Player
    private lateinit var status: StatusAction

    /** Every hit taken, in order. */
    private val hits = mutableListOf<Pair<Int, HitType>>()

    /** Every poison varp value the client was sent, in order. */
    private val shown = mutableListOf<Int>()
    private val messages = mutableListOf<String>()

    @BeforeEach fun player() {
        val attributes = AttributeMap()
        player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.attributes()).thenReturn(attributes)
        doAnswer {
            val varp = it.getArgument<Varp>(0)
            if (varp.id == POISON_VARP) shown += varp.value
            null
        }.`when`(player).sendVarp(any(Varp::class.java))
        doAnswer { messages += it.getArgument<Any>(0).toString(); null }.`when`(player).sendMessage(any())
        status = statusOf(player)
    }

    /** A fresh status action that [mob]'s own status checks also see, with every hit recorded. */
    private fun statusOf(mob: Mob): StatusAction {
        val action = StatusAction(mob)
        `when`(mob.status).thenReturn(action)
        doAnswer { hits += it.getArgument<Int>(0) to it.getArgument<HitType>(1); null }
            .`when`(mob).damage(anyInt(), any(HitType::class.java))
        return action
    }

    private fun npc(immunePoison: Boolean = false, immuneVenom: Boolean = false, health: Int = 255): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(npc.combatDef().isImmunePoison).thenReturn(immunePoison)
        `when`(npc.combatDef().isImmuneVenom).thenReturn(immuneVenom)
        `when`(npc.health).thenReturn(health)
        return npc
    }

    private fun tick(ticks: Int) = repeat(ticks) { status.run() }

    private fun drink(potion: Potion, ticks: Int) =
        status.add(PotionStatusEffect(player, StatusEffectType.ANTIPOISON, ticks.ticks, potion))

    private fun antipoison() = drink(Potion.ANTIPOISON_POTION, 150)

    private fun strangeFruit() = status.add(BasicStatusEffect(player, StatusEffectType.FRUIT_ANTIPOISON, 30.ticks,
        persistent = true, refreshable = true))

    @Test fun damageStartsAtSixAndRisesByTwoUpToTwenty() {
        assertTrue(status.add(VenomStatusEffect(player)))
        tick(29)
        assertTrue(hits.isEmpty(), "the first hit comes after 30 ticks")
        tick(1)
        assertEquals(listOf(6 to HitType.VENOM), hits)
        tick(30 * 9)
        assertEquals(listOf(6, 8, 10, 12, 14, 16, 18, 20, 20, 20), hits.map { it.first })
        assertTrue(hits.all { it.second == HitType.VENOM })
        assertTrue(status.isVenomed(), "venom never wears off by itself")
    }

    @Test fun theOrbAndTheChatTellThePlayer() {
        status.add(VenomStatusEffect(player))
        assertEquals(listOf(VENOM_VALUE), shown)
        assertEquals(1, messages.size)
        tick(90)
        assertEquals(listOf(VENOM_VALUE), shown, "nothing is sent while the venom keeps running")
        antipoison()
        assertEquals(listOf(VENOM_VALUE, 1), shown)
        antipoison()
        assertEquals(listOf(VENOM_VALUE, 1, 0), shown)
        assertEquals(1, messages.size, "venom that becomes poison is no new poison")
    }

    @Test fun venomTakesThePlaceOfPoisonAtItsNextHit() {
        status.add(PoisonStatusEffect(player, 50))
        tick(20)
        assertTrue(status.add(VenomStatusEffect(player)))
        assertTrue(status.isVenomed())
        assertFalse(status.isPoisoned())
        tick(10)
        assertEquals(listOf(6 to HitType.VENOM), hits)
    }

    @Test fun neitherPoisonNorMoreVenomChangesVenom() {
        status.add(VenomStatusEffect(player))
        tick(75)
        assertFalse(status.add(PoisonStatusEffect(player, 100)))
        assertFalse(status.add(VenomStatusEffect(player)))
        assertFalse(status.isPoisoned())
        tick(15)
        assertEquals(listOf(6, 8, 10), hits.map { it.first })
    }

    @Test fun antipoisonTurnsVenomIntoPoisonOfItsNextDamageAndASecondDoseCuresThat() {
        status.add(VenomStatusEffect(player))
        tick(100)
        assertEquals(listOf(6, 8, 10), hits.map { it.first })
        hits.clear()

        antipoison()
        assertFalse(status.isVenomed())
        assertTrue(status.isPoisoned())
        assertFalse(status.isAntiPoison(), "the first dose protects against nothing")
        assertTrue(status.needsAntiPoison())
        tick(20)
        assertEquals(listOf(12 to HitType.POISON), hits, "the poison keeps the countdown and the damage")
        tick(30 * 5)
        assertEquals(listOf(12, 12, 12, 12, 12, 11), hits.map { it.first })

        antipoison()
        assertFalse(status.isPoisoned())
        assertTrue(status.isAntiPoison())
        assertFalse(status.needsAntiPoison())
    }

    @Test fun venomIsUncuredUntilTheSecondDose() {
        status.add(PoisonStatusEffect(player, 20))
        assertFalse(status.isVenomUncured(), "ordinary poison")
        status.add(VenomStatusEffect(player))
        assertTrue(status.isVenomUncured())
        antipoison()
        assertTrue(status.isVenomUncured(), "the poison that is left of it")
        antipoison()
        assertFalse(status.isVenomUncured())
    }

    @Test fun strongestVenomBecomesPoisonOfTwenty() {
        status.add(VenomStatusEffect(player))
        tick(30 * 12)
        hits.clear()
        antipoison()
        tick(30)
        assertEquals(listOf(20 to HitType.POISON), hits)
    }

    @Test fun strangeFruitCuresVenomAndKeepsItAwayForThirtyTicks() {
        status.add(VenomStatusEffect(player))
        strangeFruit()
        assertFalse(status.isVenomed())
        assertFalse(status.isPoisoned())
        assertEquals(listOf(VENOM_VALUE, 0), shown)
        assertFalse(status.add(VenomStatusEffect(player)))
        tick(30)
        assertTrue(status.add(VenomStatusEffect(player)))
    }

    @Test fun antipoisonDoesNotStopVenomAndIsLostToIt() {
        antipoison()
        assertFalse(status.isVenomImmune())
        assertTrue(status.add(VenomStatusEffect(player)))
        assertFalse(status.isAntiPoison())
        assertEquals(listOf("You have been poisoned by venom!"), messages, "the antipoison ends without a message")
        antipoison()
        assertTrue(status.isPoisoned(), "the next dose turns the venom into poison")
    }

    @Test fun onlyAntidotePlusPlusStopsVenomAndOnlyAtFirst() {
        drink(Potion.ANTIDOTE_PLUS, 1000)
        assertFalse(status.isVenomImmune())
        drink(Potion.ANTIDOTE_PLUS_PLUS, 1200)
        assertTrue(status.isVenomImmune())
        assertFalse(status.add(VenomStatusEffect(player)))
        assertTrue(status.isAntiPoison())
        tick(59)
        assertTrue(status.isVenomImmune())
        tick(1)
        assertFalse(status.isVenomImmune())
        assertTrue(status.add(VenomStatusEffect(player)))
    }

    @Test fun firstAntidotePlusPlusAgainstVenomProtectsAgainstNothing() {
        status.add(VenomStatusEffect(player))
        drink(Potion.ANTIDOTE_PLUS_PLUS, 1200)
        assertTrue(status.isPoisoned())
        assertFalse(status.isVenomImmune())
        drink(Potion.ANTIDOTE_PLUS_PLUS, 1200)
        assertFalse(status.isPoisoned())
        assertTrue(status.isVenomImmune())
    }

    @Test fun npcImmuneToVenomAloneIsPoisonedInstead() {
        val npc = npc(immuneVenom = true)
        status = statusOf(npc)
        assertTrue(status.add(VenomStatusEffect(npc)))
        assertFalse(status.isVenomed())
        assertTrue(status.isPoisoned())
        tick(30)
        assertEquals(listOf(6 to HitType.POISON), hits)
    }

    @Test fun npcImmuneToBothTakesNeither() {
        val npc = npc(immunePoison = true, immuneVenom = true)
        status = statusOf(npc)
        assertFalse(status.add(VenomStatusEffect(npc)))
        assertFalse(status.isVenomed() || status.isPoisoned())
    }

    @Test fun npcImmuneToPoisonAloneStillTakesVenom() {
        val npc = npc(immunePoison = true)
        status = statusOf(npc)
        assertTrue(status.add(VenomStatusEffect(npc)))
        tick(60)
        assertEquals(listOf(6 to HitType.VENOM, 8 to HitType.VENOM), hits)
    }

    @Test fun npcWaitingForItsFinishingItemTakesNoVenom() {
        val npc = npc()
        `when`(npc.combat.isAwaitingExecution).thenReturn(true)
        status = statusOf(npc)
        assertFalse(status.add(VenomStatusEffect(npc)))
    }

    /** Delivers a hit of an NPC whose ordinary hits inflict venom with a chance of [chance] percent. */
    private fun npcHit(chance: Int, damage: Int = 5, accurate: Boolean = true) {
        val npc = npc()
        val attack = mock(CombatAttack::class.java, CALLS_REAL_METHODS)
        for ((name, value) in listOf("attacker" to npc, "npcVenomChance" to chance)) {
            val field = CombatAttack::class.java.getDeclaredField(name)
            field.isAccessible = true
            field.set(attack, value)
        }
        val hit = mock(CombatDamage::class.java)
        `when`(hit.attacker).thenReturn(npc)
        `when`(hit.victim).thenReturn(player)
        `when`(hit.isAccurate).thenReturn(accurate)
        `when`(hit.rawAmount).thenReturn(damage)
        attack.applyNpcPoison(hit)
    }

    @Test fun venomousNpcInflictsVenomWithItsHitsByChance() {
        `when`(player.isAlive).thenReturn(true)
        repeat(100) { npcHit(chance = 0) }
        assertFalse(status.isVenomed())
        npcHit(chance = 100, damage = 0)
        npcHit(chance = 100, accurate = false)
        assertFalse(status.isVenomed(), "only a hit that hurts inflicts venom")
        npcHit(chance = 100)
        assertTrue(status.isVenomed())
    }

    @Test fun deathEndsVenom() {
        status.add(VenomStatusEffect(player))
        @Suppress("UNCHECKED_CAST")
        val death = mock(DeathHookReceiver::class.java) as DeathHookReceiver<Player>
        `when`(death.victim).thenReturn(player)
        PreDeathReceiver(death).reset()
        assertFalse(status.isVenomed())
        assertEquals(listOf(VENOM_VALUE, 0), shown)
        tick(60)
        assertTrue(hits.isEmpty())
    }

    @Test fun logoutKeepsVenomAndItsDamage() {
        status.add(VenomStatusEffect(player))
        tick(65)
        status.save()
        assertEquals(1, player.statusEffectData.size())
        hits.clear()
        shown.clear()
        messages.clear()

        status = statusOf(player)
        status.load()
        assertTrue(status.isVenomed())
        assertEquals(listOf(VENOM_VALUE), shown)
        assertTrue(messages.isEmpty())
        tick(60)
        assertEquals(listOf(10, 12), hits.map { it.first })
    }
}
