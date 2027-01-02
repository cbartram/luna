package game.bot.scripts.combat.arena

import api.combat.npc.NpcCombatHandler
import api.item.charge.ChargedWeapons
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.ext.*
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.zulrah.Snakeling
import game.combat.npcHooks.zulrah.Zulrah
import game.combat.npcHooks.zulrah.ZulrahAttack
import game.combat.npcHooks.zulrah.ZulrahFight
import game.combat.npcHooks.zulrah.ZulrahPhase
import game.combat.npcHooks.zulrah.ZulrahRotation
import game.combat.npcHooks.zulrah.ZulrahShrine
import game.content.privateLair.LairController
import game.content.privateLair.LairCopy
import game.content.zulrah.ZulrahLair
import game.content.zulrah.ZulrahRetrieval
import game.item.toxic.SerpentineHelm
import game.item.toxic.ToxicBlowpipe
import game.item.toxic.ZulrahScales
import game.obj.entrances.SacrificialBoat
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Hit.HitType
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Fights Zulrah in the real world of the server, on a private shrine, without a client.
 *
 * @author cbartram
 */
class ZulrahWorldTest {

    /**
     * Who is in the world, with what makes each of them a guest of an event. Guests lose and count nothing, so they are
     * ordinary players until they leave.
     */
    private val bots = LinkedHashMap<Bot, Any?>()

    private val admission = Bot::class.java.getDeclaredField("eventAdmission").apply { isAccessible = true }

    private val world get() = PkArena.world

    private fun player(gear: Map<Int, Item> = emptyMap(), supplies: List<Item> = emptyList()): Bot {
        val levels = listOf(Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.RANGED, Skill.MAGIC, Skill.HITPOINTS, Skill.PRAYER)
            .associateWith { 99 }
        val kit = PkArena.Kit(BotPkPreference(Purpose.VALUE, Styles.TRIBRID, Build.RUNE_HYBRID), levels, gear, supplies)
        return PkArena.bot(kit, BotPkSkill.uniform(0.5), SacrificialBoat.PIER).also {
            bots[it] = admission.get(it)
            admission.set(it, null)
        }
    }

    private fun enter(bot: Bot, rotation: ZulrahRotation? = null): ZulrahFight {
        if (rotation == null) ZulrahLair.open(bot) else ZulrahLair.open(bot, rotation)
        bot.overlays.closeWindows()
        PkArena.tick(2)
        return checkNotNull(ZulrahLair.fightOf(bot))
    }

    @AfterEach
    fun leave() {
        bots.forEach { (bot, guest) -> admission.set(bot, guest) }
        PkArena.leave(*bots.keys.toTypedArray())
        bots.clear()
        PkArena.tick(3)
    }

    private fun heal(player: Player) {
        player.health = 99
        player.status.curePoisonAndVenom()
    }

    @Test
    fun `she follows every rotation from start to end`() {
        for (rotation in ZulrahRotation.values()) {
            val bot = player()
            val fight = enter(bot, rotation)
            val copy = LairCopy.of(bot)!!
            val phases = ArrayList<ZulrahPhase>()
            val places = ArrayList<Pair<Int, Position?>>()
            var ticks = 0
            while (fight.finishedRotations == 0 && ticks++ < 500) {
                heal(bot)
                if (phases.size == fight.phaseIndex) {
                    phases += fight.phase
                    places += fight.boss.id to copy.real(fight.boss.position)
                    assertEquals(0.5, NpcCombatHandler.spellWeakness(fight.boss, CombatSpell.FIRE_WAVE), "fire in every form")
                    assertEquals(0.0, NpcCombatHandler.spellWeakness(fight.boss, CombatSpell.WATER_WAVE))
                }
                PkArena.tick()
            }
            assertEquals(rotation.phases, phases, rotation.name)
            assertEquals(rotation.phases.map { it.form.id to it.place.tile }, places, rotation.name)
            // The wiki gives a rotation about three minutes, which are 300 ticks.
            assertTrue(ticks in 250..360, "$rotation took $ticks ticks")
            leave()
        }
    }

    @Test
    fun `clouds and snakelings come and hurt, and are gone after her death`() {
        val bot = player()
        val fight = enter(bot, ZulrahRotation.SERPENTINE_FIRST)
        val copy = LairCopy.of(bot)!!
        var cloudsSeen = 0
        var snakelingsSeen = 0
        var bitten = false
        bot.move(copy.inside(ZulrahShrine.TIPS[0]))
        repeat(70) {
            heal(bot)
            PkArena.tick()
            cloudsSeen = maxOf(cloudsSeen, fight.cloudTiles.size)
            snakelingsSeen = maxOf(snakelingsSeen, fight.livingSnakelings.size)
            bitten = bitten || bot.combat.lastDamageReceived?.attacker is Snakeling
        }
        assertEquals(8, cloudsSeen)
        assertTrue(snakelingsSeen >= 3, "$snakelingsSeen snakelings")
        assertTrue(bitten, "the snakelings attack beside her")

        val npcs = world.npcs.filter { copy.contains(it.position) }
        assertTrue(npcs.any { it is Snakeling })
        kill(bot, fight)
        repeat(12) { heal(bot); PkArena.tick() }
        assertTrue(fight.isOver)
        assertEquals(emptyList<Position>(), fight.cloudTiles)
        assertEquals(emptyList<Any>(), world.npcs.filter { copy.contains(it.position) && (it is Snakeling || it is Zulrah) })
        assertEquals(1, KillCounts.get(bot, CountedBoss.ZULRAH))
        val scales = world.items.filter { it.id == ZulrahScales.SCALES && copy.contains(it.position) }
        assertTrue(scales.sumOf { it.amount } >= 100, "scales on the shrine")
        assertTrue(scales.all { it.position == bot.position }, "the loot lies under the player")
        assertTrue(world.objects.any { it.id == ZulrahLair.SCROLL && copy.contains(it.position) })
    }

    /**
     * Lets a hit of [amount] by [bot] arrive at her.
     */
    private fun hit(bot: Bot, fight: ZulrahFight, amount: Int) {
        val damage = CombatDamageRequest.builder(bot, fight.boss, CombatDamageType.RANGED)
            .setBaseAccuracy(1.0).setBaseMaxHit(0).setFlatBonusDamage(amount).build().resolve()
        fight.boss.submitAction(CombatDamageAction(damage, ZulrahAttack(fight, CombatDamageType.RANGED), true))
    }

    private fun kill(bot: Bot, fight: ZulrahFight) {
        while (fight.boss.isAlive) {
            heal(bot)
            hit(bot, fight, 50)
            PkArena.tick()
        }
    }

    @Test
    fun `the right prayer stops her shots but not their venom`() {
        val bot = player()
        val fight = enter(bot, ZulrahRotation.SERPENTINE_FIRST)
        bot.move(LairCopy.of(bot)!!.inside(ZulrahShrine.TIPS[1]))
        // Her second phase has five ranged attacks.
        while (fight.phaseIndex < 1) {
            heal(bot)
            PkArena.tick()
        }
        bot.status.curePoisonAndVenom()
        bot.combat.prayers.activate(CombatPrayer.PROTECT_FROM_MISSILES)
        var hits = 0
        val seen = HashSet<Any>()
        while (fight.phaseIndex == 1 && fight.livingSnakelings.isEmpty()) {
            PkArena.tick()
            val hit = bot.combat.lastDamageReceived
            if (hit != null && hit.attacker === fight.boss && seen.add(hit)) {
                hits++
                assertEquals(0, hit.rawAmount.coerceAtLeast(0))
            }
        }
        assertTrue(hits >= 3, "$hits hits")
        assertTrue(bot.status.isVenomed())
    }

    @Test
    fun `a shot at a submerged Zulrah lands after she came up again`() {
        val bot = player()
        val fight = enter(bot)
        while (!fight.isSubmerged) {
            heal(bot)
            PkArena.tick()
        }
        val before = fight.boss.health
        assertFalse(bot.controllers.checkCombat(fight.boss), "nobody can attack her under water")
        hit(bot, fight, 200)
        PkArena.tick()
        assertEquals(before, fight.boss.health)
        repeat(6) { heal(bot); PkArena.tick() }
        assertTrue(before - fight.boss.health in 45..50, "${before - fight.boss.health} damage")
    }

    @Test
    fun `the priestess holds what a dead player lost`() {
        val bot = player(supplies = listOf(Item(4151), Item(4151), Item(4151), Item(4151), Item(4151), Item(995, 5_000)))
        val coins = bot.inventory.computeAmountForId(995)
        enter(bot)
        val copy = LairCopy.of(bot)!!
        bot.damage(200)
        repeat(12) { PkArena.tick() }
        assertTrue(bot.isAlive)
        assertNull(LairCopy.of(bot))
        assertTrue(copy.isClosed)
        val held = ZulrahRetrieval.items(bot)
        assertEquals(2, held.filter { it.id == 4151 }.sumOf { it.amount }, "three are kept")
        assertEquals(coins, held.filter { it.id == 995 }.sumOf { it.amount })
        assertEquals(0, ZulrahRetrieval.fee(bot))

        ZulrahRetrieval.giveBack(bot)
        assertEquals(emptyList<Item>(), ZulrahRetrieval.items(bot))
        assertEquals(coins, bot.inventory.computeAmountForId(995))
    }

    @Test
    fun `another death loses what the priestess holds`() {
        val bot = player(supplies = List(5) { Item(4151) })
        enter(bot)
        bot.damage(200)
        repeat(12) { PkArena.tick() }
        assertFalse(ZulrahRetrieval.items(bot).isEmpty())
        bot.damage(200)
        repeat(12) { PkArena.tick() }
        assertTrue(ZulrahRetrieval.items(bot).isEmpty())
    }

    @Test
    fun `a teleport and a logout end the fight`() {
        val bot = player()
        val fight = enter(bot)
        val copy = LairCopy.of(bot)!!
        // What a save takes while she is fought, such as the one of a restart.
        assertEquals(SacrificialBoat.PIER, (bot.controllers.primary as LairController).recovery(bot))
        val lumbridge = Position(3222, 3218)
        bot.move(lumbridge)
        PkArena.tick(3)
        assertEquals(lumbridge, bot.position)
        assertTrue(fight.isOver && copy.isClosed)
        assertNull(LairCopy.of(bot))
        assertEquals(0, world.npcs.count { it is Zulrah })

        val second = enter(bot)
        bots.forEach { (guest, admitted) -> admission.set(guest, admitted) }
        bot.forceLogout()
        PkArena.tick(3)
        assertTrue(second.isOver)
        assertEquals(SacrificialBoat.PIER, bot.position)
        assertTrue(bot.state != EntityState.ACTIVE)
    }

    @Test
    fun `a hundred shrines leave nothing behind, and none holds up the game`() {
        val bot = player()
        val times = ArrayList<Long>()
        repeat(100) {
            val start = System.nanoTime()
            ZulrahLair.open(bot)
            times += (System.nanoTime() - start) / 1_000_000
            assertNotNull(ZulrahLair.fightOf(bot))
            bot.overlays.closeWindows()
            PkArena.tick(2)
            bot.move(SacrificialBoat.PIER)
            PkArena.tick(3)
        }
        assertEquals(0, world.npcs.count { it is Zulrah || it is Snakeling })
        assertNull(ZulrahLair.fightOf(bot))
        // A game tick has 600 milliseconds for everybody.
        println("A shrine takes ${times.average()} ms, and ${times.max()} ms at most.")
        assertTrue(times.sorted()[50] < 60, "half of them take longer than ${times.sorted()[50]} ms")
    }

    @Test
    fun `the blowpipe kills her with darts and scales, and heals its shooter`() {
        val pipe = listOf(811 to 2_000, ZulrahScales.SCALES to 2_000)
            .fold(Item(ToxicBlowpipe.EMPTY)) { item, (id, amount) -> ChargedWeapons.load(item, id, amount).weapon }
        val helm = ChargedWeapons.load(Item(SerpentineHelm.Colour.SERPENTINE.uncharged), ZulrahScales.SCALES, 1_000).weapon
        val bot = player(mapOf(Equipment.WEAPON to pipe, Equipment.HEAD to helm))
        val fight = enter(bot, ZulrahRotation.TANZANITE_FIRST)
        bot.move(LairCopy.of(bot)!!.inside(ZulrahShrine.TIPS[1]))
        var ticks = 0
        var venomed = false
        while (!fight.isOver && ticks++ < 3_000) {
            heal(bot)
            if (!fight.isSubmerged && bot.combat.target !== fight.boss) bot.combat.attack(fight.boss)
            PkArena.tick()
            venomed = venomed || bot.status.isVenomed()
        }
        assertTrue(fight.isOver, "she still has ${fight.boss.health} hitpoints")
        assertFalse(venomed, "the helm keeps venom away")
        val left = ChargedWeapons.contents(bot.equipment[Equipment.WEAPON]).associate { it.id to it.amount }
        val darts = 2_000 - left.getValue(811)
        val scales = 2_000 - left.getValue(ZulrahScales.SCALES)
        assertTrue(darts > 50, "$darts darts")
        assertTrue(scales * 3 in darts * 3 / 2..darts * 5 / 2, "$scales scales for $darts darts")
        assertTrue(ChargedWeapons.chargesLeft(bot.equipment[Equipment.HEAD]) < 1_000)
        PkArena.tick(8)
        assertEquals(1, KillCounts.get(bot, CountedBoss.ZULRAH))
    }

}
