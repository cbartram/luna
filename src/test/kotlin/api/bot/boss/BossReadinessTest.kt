package api.bot.boss

import api.bot.action.CombatLoadout
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotGearPurpose
import io.luna.game.model.World
import io.luna.game.model.WorldYell
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.item.Item
import io.luna.game.model.mob.combat.CombatSpell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks which levels and outfits take a bot to a boss, and what a host yells about it.
 *
 * @author cbartram
 */
class BossReadinessTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initializeCombat()

        const val RUNE_SCIMITAR = 1333
        const val RUNE_TWO_HANDED = 1319
        const val DRAGON_LONGSWORD = 1305
        const val WHIP = 4151
        const val MAGIC_SHORTBOW = 861
        const val IRON_ARROW = 884
        const val ADAMANT_ARROW = 890
        val ADAMANT = mapOf(Equipment.CHEST to 1123, Equipment.LEGS to 1073, Equipment.HEAD to 1161)
        val DRAGONHIDE = mapOf(Equipment.CHEST to 1135, Equipment.LEGS to 1099)
    }

    private fun bot(level: Int, prayer: Int = 43, combat: Int = 90, defence: Int = level): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.preferences.isSkiller).thenReturn(false)
        `when`(bot.combatLevel).thenReturn(combat)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_RANGED, SKILL_MAGIC,
            SKILL_PRAYER)) {
            val wanted = when (id) { SKILL_PRAYER -> prayer; SKILL_DEFENCE -> defence; else -> level }
            `when`(bot.skill(id).staticLevel).thenReturn(wanted)
            `when`(bot.skill(id).level).thenReturn(wanted)
            val skill = bot.skill(id)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        return bot
    }

    private fun outfit(weapon: Int, armour: Map<Int, Int>, ammo: Int? = null, spell: CombatSpell? = null) =
        CombatLoadout(Array<Int?>(14) { armour[it] }.also {
            it[Equipment.WEAPON] = weapon
            it[Equipment.AMMUNITION] = ammo
        }, spell?.let { CombatSpellDefinition.getSpells()[it] })

    @Test
    fun aPartyAtTheMoleNeedsEveryLevel() {
        val mole = BossTarget.MOLE
        assertTrue(BossReadiness.levelsReady(bot(65), mole, true))
        assertFalse(BossReadiness.levelsReady(bot(64), mole, true))
        assertFalse(BossReadiness.levelsReady(bot(65, prayer = 42), mole, true))
        assertFalse(BossReadiness.levelsReady(bot(65, defence = 59), mole, true))
        assertFalse(BossReadiness.levelsReady(bot(65, combat = 64), mole, true))
    }

    @Test
    fun scurriusIsTheFirstBoss() {
        val scurrius = BossTarget.SCURRIUS
        assertTrue(BossReadiness.levelsReady(bot(50, combat = 61, defence = 45), scurrius, true))
        assertFalse(BossReadiness.levelsReady(bot(49, combat = 61, defence = 45), scurrius, true))
        assertFalse(BossReadiness.levelsReady(bot(50, combat = 61, defence = 45), scurrius, false))
        assertTrue(BossReadiness.levelsReady(bot(65, combat = 78, defence = 55), scurrius, false))
        assertFalse(BossReadiness.levelsReady(bot(64, combat = 78, defence = 55), scurrius, false))
        for (target in BossTarget.entries - scurrius) {
            assertFalse(BossReadiness.levelsReady(bot(64, combat = 78, defence = 55), target, true), "$target")
        }
    }

    @Test
    fun magicTakesTenLevelsMore() {
        assertTrue(BossReadiness.levelsReady(bot(65), BossTarget.MOLE, true, BotGearPurpose.RANGED))
        assertFalse(BossReadiness.levelsReady(bot(74), BossTarget.MOLE, true, BotGearPurpose.MAGIC))
        assertTrue(BossReadiness.levelsReady(bot(75), BossTarget.MOLE, true, BotGearPurpose.MAGIC))
    }

    @Test
    fun someBossesAreFoughtAloneAndThoseOfTheOpenWildernessOnlySo() {
        val onlyAlone = WildernessBossTrip.TARGETS + BossTarget.BRYOPHYTA + BossTarget.OBOR
        val alone = setOf(BossTarget.MOLE, BossTarget.SCURRIUS) + onlyAlone
        val strongest = bot(99, prayer = 99, combat = 126)
        for (target in BossTarget.entries) {
            fun ready(group: Boolean) = BossReadiness.styles(target).any {
                BossReadiness.levelsReady(strongest, target, group, it)
            }
            assertEquals(target in alone, ready(group = false)) { "$target" }
            assertEquals(target !in onlyAlone, ready(group = true)) { "$target" }
        }
    }

    @Test
    fun aWildernessBossIsFoughtInTheStyleThatHurtsHim() {
        fun styles(target: BossTarget) = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)
            .filter { BossReadiness.levelsReady(bot(80), target, false, it) }
        assertEquals(listOf(BotGearPurpose.RANGED), styles(BossTarget.CHAOS_FANATIC))
        assertEquals(listOf(BotGearPurpose.MELEE, BotGearPurpose.MAGIC), styles(BossTarget.CRAZY_ARCHAEOLOGIST))
        assertTrue(BossReadiness.levelsReady(bot(60, defence = 50), BossTarget.CHAOS_FANATIC, false, BotGearPurpose.RANGED))
        assertFalse(BossReadiness.levelsReady(bot(59), BossTarget.CHAOS_FANATIC, false, BotGearPurpose.RANGED))
        assertTrue(BossReadiness.levelsReady(bot(75), BossTarget.CRAZY_ARCHAEOLOGIST, false, BotGearPurpose.MAGIC))
        assertFalse(BossReadiness.levelsReady(bot(79), BossTarget.CRAZY_ARCHAEOLOGIST, false, BotGearPurpose.MELEE))
        assertFalse(BossReadiness.levelsReady(bot(80, prayer = 42), BossTarget.CHAOS_FANATIC, false, BotGearPurpose.RANGED))
    }

    @Test
    fun aLairBossTakesItsStylesAndLevels() {
        fun styles(target: BossTarget) = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)
            .filter { BossReadiness.levelsReady(bot(80, prayer = 55, defence = 75), target, false, it) }
        assertEquals(listOf(BotGearPurpose.MELEE), styles(BossTarget.CALVARION))
        assertEquals(listOf(BotGearPurpose.RANGED, BotGearPurpose.MAGIC), styles(BossTarget.ARTIO))
        assertEquals(listOf(BotGearPurpose.MELEE), styles(BossTarget.SPINDEL))
        for (target in listOf(BossTarget.CALVARION, BossTarget.ARTIO, BossTarget.SPINDEL)) {
            val purpose = BossReadiness.styles(target).first()
            fun ready(bot: Bot) = BossReadiness.levelsReady(bot, target, false, purpose)
            assertFalse(ready(bot(79, prayer = 55, defence = 75))) { "$target" }
            assertFalse(ready(bot(80, prayer = 54, defence = 75))) { "$target" }
            assertFalse(ready(bot(80, prayer = 55, defence = 74))) { "$target" }
        }
    }

    @Test
    fun venenatisTakesAPartyWithCrushingWeapons() {
        fun ready(bot: Bot, group: Boolean = true) =
            BossReadiness.levelsReady(bot, BossTarget.VENENATIS, group, BotGearPurpose.MELEE)
        assertTrue(ready(bot(75, prayer = 55, defence = 70)))
        assertFalse(ready(bot(75, prayer = 55, defence = 70), group = false))
        assertFalse(ready(bot(74, prayer = 55, defence = 70)))
        assertFalse(ready(bot(75, prayer = 54, defence = 70)))
        assertFalse(ready(bot(75, prayer = 55, defence = 69)))
        assertEquals(setOf(BotGearPurpose.MELEE), BossReadiness.styles(BossTarget.VENENATIS))
        assertTrue(BossTarget.VENENATIS in BossReadiness.CRUSHED)
    }

    @Test
    fun weakOrSlowWeaponsAndThinArmourStayAtHome() {
        val bot = bot(80)
        fun ready(target: BossTarget, weapon: Int, armour: Map<Int, Int> = ADAMANT, group: Boolean = true) =
            BossReadiness.gearReady(bot, target, group, BotGearPurpose.MELEE, outfit(weapon, armour))
        assertTrue(ready(BossTarget.MOLE, RUNE_SCIMITAR))
        assertFalse(ready(BossTarget.MOLE, RUNE_TWO_HANDED))
        assertFalse(ready(BossTarget.MOLE, RUNE_SCIMITAR, ADAMANT - Equipment.HEAD))
        assertFalse(ready(BossTarget.CHAOS_ELEMENTAL, RUNE_SCIMITAR))
        assertTrue(ready(BossTarget.CHAOS_ELEMENTAL, DRAGON_LONGSWORD))
        assertFalse(ready(BossTarget.MOLE, DRAGON_LONGSWORD, group = false))
        assertTrue(ready(BossTarget.MOLE, WHIP, group = false))
    }

    @Test
    fun highLevelsAloneDoNotMakeABotFightTheMoleWithoutCompany() {
        val bot = bot(99, prayer = 99, combat = 126)
        fun alone(weapon: Int) = BossReadiness.readyAlone(bot, BossTarget.MOLE, BotGearPurpose.MELEE,
            outfit(weapon, ADAMANT))
        assertTrue(alone(WHIP))
        assertFalse(alone(RUNE_SCIMITAR))
        assertFalse(BossReadiness.readyAlone(bot, BossTarget.MOLE, BotGearPurpose.MELEE, null))
    }

    @Test
    fun aBowIsJudgedWithItsArrows() {
        val bot = bot(80)
        fun ready(ammo: Int) = BossReadiness.gearReady(bot, BossTarget.MOLE, true, BotGearPurpose.RANGED,
            outfit(MAGIC_SHORTBOW, DRAGONHIDE, ammo))
        assertTrue(ready(ADAMANT_ARROW))
        assertTrue(BossReadiness.weaponPower(bot, MAGIC_SHORTBOW, BotGearPurpose.RANGED, IRON_ARROW) <
            BossReadiness.weaponPower(bot, MAGIC_SHORTBOW, BotGearPurpose.RANGED, ADAMANT_ARROW))
    }

    @Test
    fun magicNeedsAWaveSpell() {
        val bot = bot(80)
        fun ready(spell: CombatSpell) = BossReadiness.gearReady(bot, BossTarget.MOLE, true, BotGearPurpose.MAGIC,
            outfit(1381, emptyMap(), spell = spell))
        assertFalse(ready(CombatSpell.FIRE_BLAST))
        assertTrue(ready(CombatSpell.FIRE_WAVE))
    }

    @Test
    fun magesCastTheBestEarthSpellAtObor() {
        fun spellAt(level: Int): CombatSpell? {
            val bot = bot(level, prayer = 60, combat = 90)
            `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
            `when`(bot.magic.level).thenReturn(level)
            InventoryProductionFixtures.bank(bot, Item(1381), Item(4089), Item(4091), Item(4093), Item(556, 5_000),
                                             Item(557, 5_000), Item(560, 5_000), Item(565, 5_000))
            return BossReadiness.loadout(bot, BossTarget.OBOR, false, BotGearPurpose.MAGIC)?.spell?.spell
        }
        assertEquals(CombatSpell.EARTH_WAVE, spellAt(70))
        assertEquals(CombatSpell.EARTH_BLAST, spellAt(55))
    }

    @Test
    fun aGloryThatWasUsedOnTheWayIsStillTheSameOutfit() {
        val glory = 1712
        for (worn in listOf(glory, 1710, 1704, null)) assertTrue(CombatLoadout.passesFor(worn, glory))
        assertTrue(CombatLoadout.passesFor(null, null))
        assertFalse(CombatLoadout.passesFor(glory, null))
        assertFalse(CombatLoadout.passesFor(null, WHIP))
        assertFalse(CombatLoadout.passesFor(RUNE_SCIMITAR, WHIP))
    }

    @Test
    fun everyYellFitsTheChannelAndNamesTheBossAndTheBank() {
        BossOutingSpeechPool.load()
        val bot = bot(80)
        val phrases = generateSequence { BossOutingSpeechPool.take(bot, BossOutingSpeechPool.Speech.YELL) }
            .take(100).toSet()
        assertTrue(phrases.size > 1)
        for (phrase in phrases) for (target in BossTarget.entries) for (bank in BossMeetingPlace.BANKS) {
            val text = BossOutingSpeechPool.yellText(phrase, target, BossMeetingPlace.of(bank))
            assertTrue(WorldYell.isValid(text)) { text }
            assertFalse('{' in text) { text }
            assertTrue("bank" in text) { text }
        }
    }
}
