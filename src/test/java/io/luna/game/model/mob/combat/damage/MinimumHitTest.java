package io.luna.game.model.mob.combat.damage;

import api.bot.script.InventoryProductionFixtures;
import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import java.util.Set;
import java.util.TreeSet;
import engine.combat.prayer.CombatPrayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Checks which rolls of a hit that passed its accuracy roll can come out as 0.
 *
 * @author cbartram
 */
class MinimumHitTest {

    @BeforeAll static void bindings() {
        InventoryProductionFixtures.INSTANCE.initialize();
    }

    /** Every amount seen over enough rolls that each possible one of a small max hit comes up. */
    private static Set<Integer> rolls(CombatDamageRequest.Builder request) {
        CombatDamageRequest built = request.build();
        Set<Integer> amounts = new TreeSet<>();
        for (int roll = 0; roll < 500; roll++) {
            amounts.add(built.resolve().getRawAmount());
        }
        return amounts;
    }

    private static CombatDamageRequest.Builder hit(Mob attacker, Mob victim, CombatDamageType type, int maxHit) {
        return new CombatDamageRequest.Builder(attacker, victim, type).setBaseMaxHit(maxHit).setBaseAccuracy(1.0);
    }

    private static Player praying(CombatPrayer prayer) {
        Player victim = mock(Player.class, RETURNS_DEEP_STUBS);
        when(victim.asPlr()).thenReturn(victim);
        when(victim.getCombat().getPrayers().isActive(prayer)).thenReturn(true);
        return victim;
    }

    @Test void anAccurateHitOfAPlayerDealsAtLeastOneInEveryStyle() {
        for (CombatDamageType type : CombatDamageType.values()) {
            assertEquals(Set.of(1, 2, 3), rolls(hit(mock(Player.class), mock(Npc.class), type, 3)), type.name());
        }
    }

    @Test void anAccurateHitOfAMonsterCanStillDealNothing() {
        assertEquals(Set.of(0, 1, 2, 3),
                     rolls(hit(mock(Npc.class), mock(Npc.class), CombatDamageType.MELEE, 3)));
    }

    @Test void flatBonusDamageIsAddedToTheRollItself() {
        // Verac's set adds 1 to a roll that may be 0.
        assertEquals(Set.of(1, 2, 3, 4), rolls(hit(mock(Player.class), mock(Npc.class), CombatDamageType.MELEE, 3)
                .setFlatBonusDamage(1)));
    }

    @Test void otherZeroesStay() {
        Player player = mock(Player.class);
        Npc npc = mock(Npc.class);
        assertEquals(Set.of(0), rolls(hit(player, npc, CombatDamageType.MELEE, 0)));
        assertEquals(Set.of(0), rolls(hit(npc, praying(CombatPrayer.PROTECT_FROM_MELEE), CombatDamageType.MELEE, 9)));
        // Protection leaves a max hit of 1 at nothing.
        assertEquals(Set.of(0),
                     rolls(hit(player, praying(CombatPrayer.PROTECT_FROM_MELEE), CombatDamageType.MELEE, 1)));
        assertEquals(Set.of(1, 2, 3),
                     rolls(hit(player, praying(CombatPrayer.PROTECT_FROM_MELEE), CombatDamageType.MELEE, 5)));
        assertEquals(Set.of(0), rolls(hit(player, npc, CombatDamageType.MELEE, 9).setPercentBonusDamage(-1.0)));
        assertEquals(Set.of(-1), rolls(hit(player, npc, CombatDamageType.MAGIC, 9).disableDamage()));
        assertEquals(Set.of(0), rolls(hit(player, npc, CombatDamageType.RANGED, 9).setBaseAccuracy(0.0)));
    }
}
