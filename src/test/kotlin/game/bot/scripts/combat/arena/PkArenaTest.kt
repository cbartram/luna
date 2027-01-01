package game.bot.scripts.combat.arena

import api.predef.ext.*
import io.luna.game.model.mob.bot.brain.BotPkSkill
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/**
 * Checks that bots of every combat bracket fight each other in the arena.
 *
 * @author cbartram
 */
class PkArenaTest {

    @ParameterizedTest
    @EnumSource(PkBracket::class)
    internal fun twoBotsFightUntilOneDiesOrLeaves(bracket: PkBracket) {
        for (kit in bracket.kits) fight(kit)
    }

    private fun fight(kit: PkArena.Kit) {
        val ring = PkArena.rings.first()
        val one = PkArena.bot(kit, BotPkSkill.uniform(0.5), ring)
        val two = PkArena.bot(kit, BotPkSkill.uniform(0.5), ring.translate(3, 0))
        try {
            PkArena.tick(2)
            val fights = listOf(PkArena.fight(one, two), PkArena.fight(two, one))
            var ticks = 0
            while (one.isAlive && two.isAlive && fights.none { it.leavesPlayer } && ticks++ < 1500) PkArena.tick()
            assertTrue(ticks < 1500, "Nobody won: ${one.health} and ${two.health} health left.")
            assertTrue(one.combat.lastAttackSent != null && two.combat.lastAttackSent != null)
        } finally {
            PkArena.leave(one, two)
            PkArena.tick(5)
        }
    }
}
