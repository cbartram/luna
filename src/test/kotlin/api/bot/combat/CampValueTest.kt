package api.bot.combat

import api.bot.combat.CampValue.Foe
import api.bot.combat.CampValue.Healing
import api.bot.combat.CampValue.Supplies
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The worth of an hour at a place, with the revenants as the case where the richest kills are the worst to hunt:
 * they heal, nearly every hit of theirs lands, and the food costs more than the loot.
 *
 * @author cbartram
 */
internal class CampValueTest {

    private val healing = Healing(amount = 20, cooldown = 15, times = 16.5)

    /** A fighter of about combat 95 in metal armour, which keeps no magic or ranged attack off. */
    private val supplies = Supplies(hitpoints = 95, bites = 10, foodHeal = 14, foodPrice = 300)

    /** A revenant with the stats of the cave's definitions, and the coins a kill brought in a test world. */
    private fun revenant(hitpoints: Int, maximumHit: Int, speed: Int, respawn: Int, attack: Int, attackBonus: Int,
                         defence: Int, slashDefence: Int, loot: Double, spawns: Int) = Foe(hitpoints,
        CampValue.damagePerTick(CampValue.roll(95, 67), CampValue.roll(defence + 1, slashDefence),
            CampValue.maximumHit(95, 66), 4, hitpoints),
        CampValue.damagePerTick(CampValue.roll(attack + 1, attackBonus), CampValue.roll(90, -20), maximumHit, speed,
            supplies.hitpoints), respawn, spawns, loot, healing)

    private fun hour(foe: Foe) = CampValue.worth(supplies, listOf(foe), others = 1, travelTicks = 200,
        deathCost = 100_000)

    @Test
    fun theStrongRevenantsAreWorthLessThanTheWeakOnes() {
        val goblin = hour(revenant(14, 3, 5, 83, 15, 37, 14, 28, 738.0, 6))
        val pyrefiend = hour(revenant(48, 5, 5, 60, 67, 0, 33, 40, 2981.0, 4))
        val hobgoblin = hour(revenant(72, 8, 4, 50, 60, 25, 41, 60, 3353.0, 4))
        val cyclops = hour(revenant(110, 16, 6, 50, 70, 0, 49, 130, 5645.0, 4))
        val ork = hour(revenant(105, 20, 5, 27, 130, 50, 60, 150, 8162.0, 4))

        assertTrue(goblin.coinsAnHour > 50_000, "$goblin")
        assertTrue(pyrefiend.coinsAnHour > 50_000, "$pyrefiend")
        assertTrue(hobgoblin.coinsAnHour < minOf(goblin.coinsAnHour, pyrefiend.coinsAnHour), "$hobgoblin")
        assertTrue(cyclops.coinsAnHour < 0, "$cyclops")
        assertTrue(ork.coinsAnHour < 0, "$ork")
        assertTrue(cyclops.deathsAnHour > 1.0 && goblin.deathsAnHour == 0.0)
    }

    @Test
    fun theHitpointsOfTheKillsAreCounted() {
        val foe = Foe(80, dealtATick = 2.0, takenATick = 0.0, respawnTicks = 0, spawns = 10, loot = 1.0)

        val worth = CampValue.worth(supplies, listOf(foe), others = 0, travelTicks = 0, deathCost = 0)

        assertEquals(80.0 * worth.killsAnHour, worth.hitpointsAnHour, 1e-6)
    }

    @Test
    fun aMonsterThatHealsTakesLonger() {
        val foe = Foe(100, dealtATick = 2.0, takenATick = 0.0, respawnTicks = 0, spawns = 1, loot = 1.0)

        assertEquals(50.0, CampValue.fightTicks(foe), 1e-9)
        // Below half health it takes 50 damage at 2.0 less 1.0 a tick.
        assertEquals(75.0, CampValue.fightTicks(foe.copy(healing = Healing(10, 10, 100.0))), 1e-9)
        // It runs out of heals, so the fight never takes longer than the damage of all of them.
        assertEquals(60.0, CampValue.fightTicks(foe.copy(healing = Healing(10, 10, 2.0))), 1e-9)
    }

    @Test
    fun othersAtThePlaceShareItsSpawns() {
        val foe = Foe(10, dealtATick = 5.0, takenATick = 0.0, respawnTicks = 58, spawns = 2, loot = 100.0)

        val alone = CampValue.worth(supplies, listOf(foe), 0, 0, 0)
        val crowded = CampValue.worth(supplies, listOf(foe), 3, 0, 0)

        assertEquals(200.0, alone.killsAnHour, 1.0)
        assertEquals(50.0, crowded.killsAnHour, 1.0)
        assertTrue(alone.coinsAnHour > crowded.coinsAnHour)
    }
}
