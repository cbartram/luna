package game.content

import api.bot.script.InventoryProductionFixtures
import api.combat.specialAttack.SpecialAttackHandler
import game.content.championsChallenge.Champion
import game.content.championsChallenge.ChampionRule
import game.content.championsChallenge.ChampionsChallenge
import game.content.duelArena.DuelArena
import game.content.duelArena.DuelController
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks that the "no special attacks" rules stop every special attack button.
 *
 * @author cbartram
 */
class SpecialAttackRuleTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun aDuelWithoutSpecialsStopsEveryButton() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val duel = mock(DuelArena.Duel::class.java)
        `when`(duel.rules).thenReturn(-1)
        val controller = DuelController(player, duel)
        for (button in SpecialAttackHandler.BUTTONS) {
            assertFalse(controller.event(ButtonClickEvent(player, button)), "button $button")
        }
    }

    @Test
    fun aChampionWithoutSpecialsStopsEveryButton() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val champion = Champion.entries.first { it.rule == ChampionRule.NO_SPECIAL }
        val controller = ChampionsChallenge.FightController(player, champion)
        for (button in SpecialAttackHandler.BUTTONS) {
            assertFalse(controller.event(ButtonClickEvent(player, button)), "button $button")
        }
    }
}
