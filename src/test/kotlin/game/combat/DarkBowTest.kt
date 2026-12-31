package game.combat

import api.bot.action.CombatLoadout
import api.bot.action.estimateCombatThreat
import api.bot.script.InventoryProductionFixtures
import engine.bot.gear.BotEquipmentPreferences
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotGearSelector
import engine.combat.prayer.CombatPrayer
import game.combat.specialAttacks.DarkBowSpecialAttack
import game.player.Sound
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.chunk.Chunk
import io.luna.game.model.chunk.ChunkRepository
import io.luna.game.model.def.AmmoDefinition
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.AvasDevice
import io.luna.game.model.mob.combat.CombatStance
import io.luna.game.model.mob.combat.CombatStyle
import io.luna.game.model.mob.combat.Weapon
import io.luna.game.model.mob.combat.attack.DarkBowCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.state.PlayerRangedCombat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Fires the dark bow with real equipment and definitions.
 *
 * @author cbartram
 */
class DarkBowTest {

    private companion object {
        const val DARK_BOW = 8116
        const val MAGIC_SHORTBOW = 861
        const val YEW_LONGBOW = 855
        const val BRONZE_ARROW = 882
        const val RUNE_ARROW = 892
        const val DRAGON_ARROW = 8057

        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var player: Bot
    private lateinit var equipment: Equipment
    private lateinit var ranged: PlayerRangedCombat
    private lateinit var victim: Npc
    private val dropped = ArrayList<GroundItem>()

    @BeforeEach
    fun setUp() {
        player = InventoryProductionFixtures.bot()
        equipment = Equipment(player)
        ranged = PlayerRangedCombat(player)
        val world = mock(World::class.java, RETURNS_DEEP_STUBS)
        val groundItems = mock(GroundItemList::class.java)
        `when`(groundItems.register(any())).thenAnswer { dropped.add(it.getArgument(0)) }
        `when`(world.items).thenReturn(groundItems)
        `when`(player.world).thenReturn(world)
        `when`(player.context.world.chunks.load(any<Chunk>())).thenReturn(mock(ChunkRepository::class.java))
        `when`(player.equipment).thenReturn(equipment)
        `when`(player.position).thenReturn(Position(3200, 3200))
        `when`(player.skill(Skill.RANGED).level).thenReturn(99)
        `when`(player.skill(Skill.RANGED).staticLevel).thenReturn(99)
        `when`(player.skills.getSkill(Skill.RANGED).level).thenReturn(99)
        `when`(player.combat.ranged).thenReturn(ranged)
        // The game looks at the slot again whenever it changes.
        `when`(player.combat.ammoDef).thenAnswer {
            ranged.refreshAmmo(Equipment.AMMUNITION)
            ranged.ammo
        }
        `when`(player.combat.stance).thenReturn(CombatStance.ACCURATE)
        `when`(player.combat.styleDef).thenReturn(CombatStyleDefinition.ALL.getValue(CombatStyle.DARK_BOW_RAPID))
        victim = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(victim.size()).thenReturn(1)
        `when`(victim.position).thenReturn(Position(3203, 3200))
        equipment.set(Equipment.WEAPON, Item(DARK_BOW))
    }

    /**
     * An attack that remembers the strength of the arrows for every roll.
     */
    private open inner class Shot : DarkBowCombatAttack(player, victim) {
        val strengths = ArrayList<Int>()

        override fun calculateDamage(other: io.luna.game.model.mob.Mob): CombatDamage {
            strengths += attacker.combat.ammoDef.strength
            return CombatDamageRequest.builder(attacker, other, CombatDamageType.RANGED)
                .setBaseAccuracy(1.0).setBaseMaxHit(10).build().resolve()
        }

        fun fire(): Boolean {
            onAttack(calculateDamage(victim)) ?: return false
            attack()
            return true
        }

        fun sound(): Sound = attackSound
    }

    private fun arrows(id: Int, amount: Int) {
        equipment.set(Equipment.AMMUNITION, Item(id, amount))
        ranged.refreshAmmo(Equipment.AMMUNITION)
    }

    private fun left(): Int = equipment[Equipment.AMMUNITION]?.amount ?: 0

    /**
     * The ticks until each arrow hits, without the tick that the queue of impacts adds.
     */
    private fun hitDelays(): List<Int> = mockingDetails(victim.combat.impacts).invocations
        .filter { it.method.name == "schedule" }.map { it.getArgument<Int>(0) - 1 }

    @Test
    fun `every attack fires two arrows and one when only one is left`() {
        arrows(RUNE_ARROW, 5)
        repeat(2) {
            val shot = Shot()
            assertEquals(Sound.DARK_BOW_TWO_ARROWS, shot.sound())
            assertTrue(shot.fire())
            assertEquals(2, shot.strengths.size)
        }
        assertEquals(4, hitDelays().size)
        val taken = 5 - left()
        assertTrue(taken == 4, "$taken arrows were taken")

        val last = Shot()
        assertEquals(Sound.DARK_BOW_ONE_ARROW, last.sound())
        assertTrue(last.fire())
        assertEquals(1, last.strengths.size)
        assertEquals(5, hitDelays().size)
        assertEquals(0, left())
        assertFalse(Shot().fire())
    }

    @Test
    fun `the last two arrows both hit with their strength`() {
        arrows(DRAGON_ARROW, 2)
        val shot = Shot()
        assertTrue(shot.fire())
        assertEquals(listOf(60, 60), shot.strengths)
        assertEquals(0, left())
    }

    @Test
    fun `the arrows hit when the wiki says so`() {
        for (distance in 1..10) {
            `when`(victim.position).thenReturn(Position(3200 + distance, 3200))
            clearInvocations(victim.combat.impacts)
            arrows(RUNE_ARROW, 2)
            assertTrue(Shot().fire())
            assertEquals(listOf(1 + (3 + distance) / 6, 1 + (2 + distance) / 3), hitDelays(), "distance $distance")
        }
    }

    @Test
    fun `a device of Ava rolls for each arrow`() {
        equipment.set(Equipment.CAPE, Item(AvasDevice.ACCUMULATOR.id))
        val back = IntArray(3)
        val shots = 4_000
        repeat(shots) {
            arrows(RUNE_ARROW, 2)
            assertTrue(Shot().fire())
            back[left()]++
        }
        // Four in five arrows do not break, and nine in ten of those come back.
        val chance = 0.72
        assertEquals((1 - chance) * (1 - chance), back[0] / shots.toDouble(), 0.03, "none")
        assertEquals(2 * chance * (1 - chance), back[1] / shots.toDouble(), 0.03, "one")
        assertEquals(chance * chance, back[2] / shots.toDouble(), 0.03, "both")
    }

    @Test
    fun `only the dark bow fires dragon arrows, and it fires the others up to them`() {
        assertEquals(setOf(DARK_BOW), AmmoDefinition.ALL.getValue(AmmoType.DRAGON_ARROW).weapons)
        assertEquals(60, AmmoDefinition.ALL.getValue(AmmoType.DRAGON_ARROW).strength)
        val fired = AmmoDefinition.ALL.values.filter { DARK_BOW in it.weapons }
        assertEquals(setOf(AmmoType.BRONZE_ARROW, AmmoType.IRON_ARROW, AmmoType.STEEL_ARROW, AmmoType.MITHRIL_ARROW,
            AmmoType.ADAMANT_ARROW, AmmoType.RUNE_ARROW, AmmoType.ICE_ARROW, AmmoType.BROAD_ARROW,
            AmmoType.DRAGON_ARROW), fired.map { it.type }.toSet())
        fired.forEach { assertNotNull(it.doubleGraphic, "${it.type}") }

        equipment.set(Equipment.WEAPON, Item(MAGIC_SHORTBOW))
        arrows(DRAGON_ARROW, 10)
        assertFalse(Shot().fire())
        assertEquals(10, left())
    }

    @Test
    fun `the bow has its speed, range and requirement`() {
        val type = WeaponDefinition.ALL.retrieve(DARK_BOW).typeDef
        assertEquals(Weapon.DARK_BOW, type.type)
        assertEquals(mapOf(CombatStyle.DARK_BOW_ACCURATE to 9, CombatStyle.DARK_BOW_RAPID to 8,
            CombatStyle.DARK_BOW_LONGRANGE to 9), type.styles.associate { it.type to it.speed })
        assertTrue(type.styles.all { it.range == 10 })
        val equipment = EquipmentDefinition.ALL.retrieve(DARK_BOW)
        assertTrue(equipment.isTwoHanded)
        assertEquals(95, equipment.getBonus(io.luna.game.model.item.Equipment.EquipmentBonus.RANGED_ATTACK.index))
        assertEquals(listOf(60), equipment.requirements.map { it.level })
    }

    @Test
    fun `the special attack needs two arrows and takes its energy once`() {
        val bar = player.combat.specialBar
        `when`(bar.checkEnergy(anyInt())).thenReturn(true)
        arrows(DRAGON_ARROW, 1)
        assertNull(DarkBowSpecialAttack(player, victim).onAttack(null))
        assertEquals(1, left())
        verify(bar, never()).drain(anyInt(), anyBoolean())

        arrows(DRAGON_ARROW, 2)
        val special = DarkBowSpecialAttack(player, victim)
        assertNotNull(special.onAttack(special.calculateDamage(victim)))
        verify(bar).drain(DarkBowSpecialAttack.ENERGY_COST, true)
        assertEquals(0, left())
        assertEquals(DarkBowSpecialAttack.ENERGY_COST, 55)
        special.attack()
        assertEquals(listOf(2, 2), hitDelays())
    }

    @Test
    fun `the special attacks deal their least and most damage`() {
        arrows(RUNE_ARROW, 100)
        assertEquals(5, least(DarkBowSpecialAttack(player, victim)))
        arrows(DRAGON_ARROW, 100)
        val dragons = DarkBowSpecialAttack(player, victim)
        assertEquals(8, least(dragons))
        `when`(player.combat.getDefaultMaxHit(CombatDamageType.RANGED)).thenReturn(200)
        val hits = List(400) { dragons.calculateDamage(victim).rawAmount }
        assertTrue(hits.all { it in 8..48 }, "$hits")
    }

    private fun least(attack: DarkBowSpecialAttack): Int = List(400) { attack.calculateDamage(victim).rawAmount }.min()

    @Test
    fun `a miss deals the least damage and protection prayers lower both limits`() {
        fun hit(target: io.luna.game.model.mob.Mob, accuracy: Double) =
            CombatDamageRequest.builder(player, target, CombatDamageType.RANGED).setBaseAccuracy(accuracy)
                .setBaseMaxHit(1_000).setDamageLimits(8, 48).build().resolve()

        assertEquals(8, hit(victim, 0.0).rawAmount)
        assertFalse(hit(victim, 0.0).isAccurate)
        val praying = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(praying.asPlr()).thenReturn(praying)
        `when`(praying.combat.prayers.isActive(CombatPrayer.PROTECT_FROM_MISSILES)).thenReturn(true)
        assertEquals(4, hit(praying, 0.0).rawAmount)
        assertEquals(28, List(300) { hit(praying, 1.0).rawAmount }.max())
        assertEquals(48, List(300) { hit(victim, 1.0).rawAmount }.max())
    }

    @Test
    fun `bots only want rune and dragon arrows for the bow, and dragon arrows for no other`() {
        assertEquals(setOf(AmmoType.RUNE_ARROW, AmmoType.DRAGON_ARROW),
            CombatLoadout.requestedAmmo(DARK_BOW).map { it.type }.toSet())
        assertTrue(CombatLoadout.usableAmmo(DARK_BOW).none { BRONZE_ARROW in it.ammo })
        assertTrue(CombatLoadout.usableAmmo(MAGIC_SHORTBOW).none { DRAGON_ARROW in it.ammo })
        assertTrue(CombatLoadout.usableAmmo(MAGIC_SHORTBOW).any { BRONZE_ARROW in it.ammo })
    }

    @Test
    fun `both special attacks show and land two arrows`() {
        `when`(player.combat.specialBar.checkEnergy(anyInt())).thenReturn(true)
        val chunk = mock(ChunkRepository::class.java)
        `when`(player.context.world.chunks.load(any<Chunk>())).thenReturn(chunk)
        for ((arrow, graphics) in mapOf(RUNE_ARROW to 4, DRAGON_ARROW to 2)) {
            clearInvocations(chunk, victim.combat.impacts)
            arrows(arrow, 2)
            val special = DarkBowSpecialAttack(player, victim)
            assertNotNull(special.onAttack(special.calculateDamage(victim)))
            special.attack()
            // The smoke of Descent of Darkness flies around the arrows, the heads of the dragons take their place.
            assertEquals(graphics, mockingDetails(chunk).invocations.count { it.method.name == "queueUpdate" })
            assertEquals(2, hitDelays().size)
        }
    }

    @Test
    fun `the threat of the bow counts both arrows`() {
        `when`(player.combat.weapon.isRanged).thenReturn(true)
        `when`(player.combat.weapon.speed).thenReturn(8)
        `when`(player.combat.magic.selectedSpell).thenReturn(CombatSpellDefinition.NONE)
        `when`(player.combat.magic.autocastSpell).thenReturn(CombatSpellDefinition.NONE)
        `when`(player.combat.getDefaultMaxHit(CombatDamageType.RANGED)).thenReturn(20)
        val defender = InventoryProductionFixtures.bot()
        val armour = Equipment(defender)
        `when`(defender.equipment).thenReturn(armour)
        arrows(RUNE_ARROW, 10)
        equipment.set(Equipment.WEAPON, Item(YEW_LONGBOW))
        assertEquals(20, estimateCombatThreat(player, defender, capability = false).maximumHit)
        equipment.set(Equipment.WEAPON, Item(DARK_BOW))
        assertEquals(40, estimateCombatThreat(player, defender, capability = false).maximumHit)
    }

    @Test
    fun `bots count both arrows, and keep a Magic shortbow instead of the bow`() {
        fun score(id: Int) = BotEquipmentPreferences.score(player, BotGearSelector.ALL_GEAR_IDS.value.getValue(id),
            BotGearPurpose.RANGED)
        assertEquals(2, WeaponDefinition.ALL.retrieve(DARK_BOW).type.shots)
        assertEquals(1, WeaponDefinition.ALL.retrieve(MAGIC_SHORTBOW).type.shots)
        assertTrue(score(DARK_BOW) in (score(YEW_LONGBOW) + 1) until score(MAGIC_SHORTBOW),
            "${score(YEW_LONGBOW)}, ${score(DARK_BOW)}, ${score(MAGIC_SHORTBOW)}")
    }
}
