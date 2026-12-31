package api.item.charge

import api.bot.action.estimateCombatThreat
import api.bot.script.InventoryProductionFixtures
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import io.luna.game.model.Position
import io.luna.game.model.chunk.Chunk
import io.luna.game.model.World
import io.luna.game.model.chunk.ChunkRepository
import io.luna.game.model.chunk.ChunkUpdatableRequest
import io.luna.game.model.def.AmmoDefinition
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.def.EquipmentPoisonDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatStance
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.state.PlayerRangedCombat
import io.luna.net.msg.out.AddProjectileMessageWriter
import io.luna.util.Rational
import io.luna.util.parser.impl.EquipmentPoisonDefinitionFileParser
import io.netty.buffer.Unpooled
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
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.OptionalInt

/**
 * Fires weapons that hold their own ammunition, with definitions of the test's own.
 *
 * @author cbartram
 */
class LoadedAmmunitionTest {

    private companion object {
        const val PIPE_EMPTY = 1381
        const val PIPE_CHARGED = 1383
        const val SCALES = 314
        const val IRON_DART = 807
        const val RUNE_DART = 811
        const val RUNE_DART_POISONED = 817
        const val RUNE_ARROW = 892
        const val RUNE_ARROW_POISONED = 893

        @BeforeAll
        @JvmStatic
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            if (EquipmentPoisonDefinition.ALL.get(RUNE_DART_POISONED).isEmpty) {
                EquipmentPoisonDefinitionFileParser().run()
            }
        }

        fun pipe(useChance: Double = 1.0) = ChargedWeaponDefinition(
            PIPE_EMPTY, PIPE_CHARGED, OptionalInt.of(3), OptionalInt.of(4),
            ImmutableList.of(
                Hold("scales", ImmutableSet.of(SCALES), 10_000, 1, useChance),
                Hold(
                    "darts", ImmutableSet.of(IRON_DART, RUNE_DART, RUNE_DART_POISONED, RUNE_ARROW), 10_000, 1,
                    useChance, true, 0
                )
            )
        )
    }

    private lateinit var player: Player
    private lateinit var equipment: Equipment
    private lateinit var ranged: PlayerRangedCombat
    private lateinit var victim: Npc
    private lateinit var chunk: ChunkRepository
    private val dropped = ArrayList<GroundItem>()

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinition.loadAll(listOf(pipe()))
        val bot = InventoryProductionFixtures.bot()
        player = bot
        equipment = Equipment(bot)
        ranged = PlayerRangedCombat(bot)
        val world = mock(World::class.java, RETURNS_DEEP_STUBS)
        val groundItems = mock(GroundItemList::class.java)
        `when`(groundItems.register(any())).thenAnswer { dropped.add(it.getArgument(0)) }
        `when`(world.items).thenReturn(groundItems)
        `when`(bot.world).thenReturn(world)
        chunk = mock(ChunkRepository::class.java)
        `when`(bot.context.world.chunks.load(any<Chunk>())).thenReturn(chunk)
        `when`(bot.equipment).thenReturn(equipment)
        `when`(bot.position).thenReturn(Position(3200, 3200))
        `when`(bot.skill(Skill.RANGED).level).thenReturn(99)
        `when`(bot.skill(Skill.RANGED).staticLevel).thenReturn(99)
        `when`(bot.skills.getSkill(Skill.RANGED).level).thenReturn(99)
        `when`(bot.combat.ranged).thenReturn(ranged)
        `when`(bot.combat.ammoDef).thenAnswer { ranged.ammo }
        `when`(bot.combat.stance).thenReturn(CombatStance.ACCURATE)
        victim = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(victim.position).thenReturn(Position(3203, 3200))
        `when`(victim.size()).thenReturn(1)
    }

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    private fun pipeWith(dart: Int, darts: Int, scales: Int = darts): Item {
        var weapon = Item(PIPE_EMPTY)
        if (scales > 0) weapon = ChargedWeapons.load(weapon, SCALES, scales).weapon
        if (darts > 0) weapon = ChargedWeapons.load(weapon, dart, darts).weapon
        return weapon
    }

    private fun wield(item: Item) {
        equipment.set(Equipment.WEAPON, item)
    }

    private fun held(id: Int): Int =
        ChargedWeapons.contents(equipment[Equipment.WEAPON]).filter { it.id == id }.sumOf { it.amount }

    private fun definitionOf(dart: Int): AmmoDefinition =
        AmmoDefinition.NO_AMMO_WEAPONS[dart] ?: AmmoDefinition.AMMO_REQUIRING_WEAPONS.getValue(dart)

    /**
     * A shot that records its max hit when the damage is rolled, and whose ammunition lands when the test says so.
     */
    private inner class Shot(built: AmmoDefinition = ranged.ammo) :
        PlayerRangedCombatAttack(player, victim, style(), built) {
        var maxHit = 0

        override fun recoverAmmoAtLaunch() = false

        override fun getPoisonChance() = Rational(1, 1)

        /**
         * Runs the steps of an attack in their order.
         */
        fun fire(): Boolean {
            maxHit = CombatFormula.calculatePhysicalMaxHit(player, CombatFormula.PhysicalType.RANGED)
            onAttack(mock(CombatDamage::class.java)) ?: return false
            attack()
            return true
        }

        fun land() = recoverAmmo(Position(3203, 3200), 0)

        fun hit() {
            val damage = mock(CombatDamage::class.java, RETURNS_DEEP_STUBS)
            `when`(damage.rawAmount).thenReturn(5)
            `when`(damage.hasLaunchExperience()).thenReturn(true)
            `when`(damage.victim).thenReturn(victim)
            onDamageApplied(damage)
        }
    }

    private fun style(): CombatStyleDefinition {
        val style = mock(CombatStyleDefinition::class.java)
        `when`(style.speed).thenReturn(3)
        `when`(style.range).thenReturn(5)
        return style
    }

    /**
     * The projectile id that was sent last.
     */
    private fun sentProjectile(): Int {
        val captor = ArgumentCaptor.forClass(ChunkUpdatableRequest::class.java)
        verify(chunk, atLeast(1)).queueUpdate(captor.capture())
        val buffer = Unpooled.buffer()
        try {
            (captor.allValues.last().message as AddProjectileMessageWriter).write(player, buffer)
            buffer.skipBytes(5)
            return buffer.readUnsignedShort()
        } finally {
            buffer.release()
        }
    }

    private fun projectileOf(dart: Int) =
        definitionOf(dart).projectile.apply(player, victim).let { projectile ->
            val buffer = Unpooled.buffer()
            try {
                (projectile.displayMessage(0) as AddProjectileMessageWriter).write(player, buffer)
                buffer.skipBytes(5)
                buffer.readUnsignedShort()
            } finally {
                buffer.release()
            }
        }

    private fun poisonings() = mockingDetails(victim.status).invocations.count { it.method.name == "add" }

    @Test
    fun `the dart inside sets strength, graphics and projectile, and the quiver changes nothing`() {
        wield(pipeWith(IRON_DART, 5))
        val iron = Shot()
        assertTrue(iron.fire())
        verify(player).graphic(definitionOf(IRON_DART).startGraphic)
        assertEquals(projectileOf(IRON_DART), sentProjectile())

        equipment.set(Equipment.AMMUNITION, Item(RUNE_ARROW, 50))
        val ironWithArrows = Shot()
        assertTrue(ironWithArrows.fire())
        assertEquals(iron.maxHit, ironWithArrows.maxHit)
        assertEquals(projectileOf(IRON_DART), sentProjectile())

        wield(pipeWith(RUNE_DART, 5))
        val rune = Shot()
        assertTrue(rune.fire())
        assertTrue(rune.maxHit > iron.maxHit, "${rune.maxHit} against ${iron.maxHit}")
        verify(player).graphic(definitionOf(RUNE_DART).startGraphic)
        assertEquals(projectileOf(RUNE_DART), sentProjectile())
        assertSame(definitionOf(RUNE_DART), rune.launchedAmmo)
        assertEquals(50, equipment[Equipment.AMMUNITION]!!.amount)
    }

    @Test
    fun `only poisoned darts poison, whatever is in the quiver`() {
        equipment.set(Equipment.AMMUNITION, Item(RUNE_ARROW_POISONED, 50))
        wield(pipeWith(RUNE_DART, 5))
        val plain = Shot()
        assertTrue(plain.fire())
        plain.hit()
        assertEquals(0, poisonings())

        wield(pipeWith(RUNE_DART_POISONED, 1))
        val poisoned = Shot()
        assertTrue(poisoned.fire())
        wield(pipeWith(IRON_DART, 5))
        poisoned.hit()
        assertEquals(1, poisonings())
    }

    @Test
    fun `a weapon swapped for one with the same id fires its own dart`() {
        wield(pipeWith(IRON_DART, 5))
        val old = definitionOf(IRON_DART)
        val prepared = Shot(
            AmmoDefinition(old.type, old.strength, old.startGraphic, Graphic(100), old.projectile,
                old.projectileId, old.doubleGraphic, old.ammo, old.weapons)
        )
        wield(pipeWith(RUNE_DART_POISONED, 5))
        clearInvocations(player)
        assertTrue(prepared.fire())

        verify(player).graphic(definitionOf(RUNE_DART_POISONED).startGraphic)
        assertEquals(projectileOf(RUNE_DART_POISONED), sentProjectile())
        assertEquals(4, held(RUNE_DART_POISONED))
        prepared.hit()
        assertEquals(1, poisonings())
        // The fired dart has no end graphic, so the one that the shot was prepared with is not shown.
        assertNull(definitionOf(RUNE_DART_POISONED).endGraphic)
        verify(victim, never()).graphic(any())
        repeat(20) {
            val shot = Shot()
            wield(pipeWith(RUNE_DART, 1))
            assertTrue(shot.fire())
            shot.land()
        }
        assertTrue(dropped.isNotEmpty())
        assertTrue(dropped.all { it.id == RUNE_DART })
    }

    @Test
    fun `running out of darts or scales stops the shot and uses nothing`() {
        equipment.set(Equipment.AMMUNITION, Item(RUNE_ARROW, 50))
        val cases = listOf(
            pipeWith(RUNE_DART, darts = 0, scales = 3) to "darts",
            pipeWith(RUNE_DART, darts = 3, scales = 0) to "scales",
            Item(PIPE_EMPTY) to "scales and darts"
        )
        for ((weapon, missing) in cases) {
            wield(weapon)
            val before = ChargedWeapons.contents(weapon).map { it.id to it.amount }
            clearInvocations(player, chunk)

            assertFalse(Shot().fire(), missing)
            assertFalse(ranged.removeAmmo(), missing)

            assertEquals(before, ChargedWeapons.contents(equipment[Equipment.WEAPON]).map { it.id to it.amount })
            assertEquals(50, equipment[Equipment.AMMUNITION]!!.amount)
            verify(player, atLeast(1))
                .sendMessage("Your ${weapon.itemDef.name} does not have enough $missing.")
            verify(chunk, never()).queueUpdate(any())
        }
    }

    @Test
    fun `darts in the weapon, on the ground and broken add up to those loaded`() {
        ChargedWeaponDefinition.loadAll(listOf(pipe(useChance = 0.5)))
        val loaded = 1_000
        wield(pipeWith(RUNE_DART, loaded, scales = 10_000))
        var broken = 0
        var saved = 0
        var shots = 0
        while (true) {
            val before = held(RUNE_DART)
            val grounded = dropped.size
            val shot = Shot()
            if (!shot.fire()) break
            shot.land()
            shot.land()
            shots++
            val used = before - held(RUNE_DART)
            val landed = dropped.size - grounded
            assertTrue(landed <= used, "a saved dart must not be on the ground as well")
            if (used == 0) saved++
            broken += used - landed
            assertEquals(loaded, held(RUNE_DART) + dropped.sumOf { it.amount } + broken)
        }
        assertEquals(0, held(RUNE_DART))
        assertTrue(shots > loaded)
        assertTrue(saved > 0 && broken > 0 && dropped.isNotEmpty())
        assertTrue(dropped.all { it.id == RUNE_DART })
    }

    @Test
    fun `the last dart keeps its damage, poison and recovery although the weapon is empty`() {
        var recovered = false
        repeat(50) {
            wield(pipeWith(RUNE_DART_POISONED, 1))
            val shot = Shot()
            assertTrue(shot.fire())
            assertEquals(PIPE_EMPTY, equipment[Equipment.WEAPON]!!.id)
            assertNotNull(shot.launchedAmmo)
            assertTrue(shot.maxHit > 0)
            clearInvocations(victim.status)
            shot.hit()
            assertEquals(1, poisonings())
            shot.land()
            recovered = recovered || dropped.any { it.id == RUNE_DART_POISONED }
        }
        assertTrue(recovered)
    }

    @Test
    fun `arrows inside a weapon are fired too`() {
        repeat(30) {
            wield(pipeWith(RUNE_ARROW, 1))
            val shot = Shot()
            assertTrue(shot.fire())
            shot.land()
        }
        assertEquals(projectileOf(RUNE_ARROW), sentProjectile())
        assertNull(equipment[Equipment.AMMUNITION])
        assertTrue(dropped.isNotEmpty() && dropped.all { it.id == RUNE_ARROW })
    }

    @Test
    fun `the threat of a weapon with its own ammunition counts what is inside`() {
        `when`(player.combat.weapon.isRanged).thenReturn(true)
        `when`(player.combat.magic.selectedSpell).thenReturn(CombatSpellDefinition.NONE)
        `when`(player.combat.magic.autocastSpell).thenReturn(CombatSpellDefinition.NONE)
        `when`(player.combat.weapon.speed).thenReturn(3)
        val defender = InventoryProductionFixtures.bot()
        val armour = Equipment(defender)
        `when`(defender.equipment).thenReturn(armour)

        wield(Item(PIPE_EMPTY))
        val empty = estimateCombatThreat(player, defender, capability = false)
        wield(pipeWith(RUNE_DART, 5))
        `when`(player.combat.getDefaultMaxHit(CombatDamageType.RANGED)).thenReturn(20)
        val loaded = estimateCombatThreat(player, defender, capability = false)

        assertEquals(0, empty.maximumHit)
        assertEquals(20, loaded.maximumHit)
    }
}
