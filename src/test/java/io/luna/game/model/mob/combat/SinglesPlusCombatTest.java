package io.luna.game.model.mob.combat;

import game.combat.npcHooks.CombatCompanion;
import io.luna.game.action.ActionQueue;
import io.luna.game.model.Position;
import io.luna.game.model.World;
import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.MobReferenceFixtures;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.combat.damage.CombatDamage;
import io.luna.game.model.mob.combat.damage.CombatDamageAction;
import io.luna.game.model.mob.combat.state.NpcCombatContext;
import io.luna.game.model.mob.combat.state.PlayerCombatContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Verifies who may attack whom in a singles plus area, with two and three players and a boss.
 *
 * @author cbartram
 */
class SinglesPlusCombatTest {

    /**
     * A tile in Hunter's End.
     */
    private static final Position DEN = new Position(1759, 11540);

    /**
     * A tile under the rules of plain single combat.
     */
    private static final Position SINGLE = new Position(100, 100);

    private final World world = mock(World.class, RETURNS_DEEP_STUBS);
    private int slot = 1;

    @BeforeAll static void bindings() {
        api.bot.script.InventoryProductionFixtures.INSTANCE.initializeCombat();
    }

    @Test void aPlayerTakesThePlaceOfTheMonster() {
        Player victim = player(DEN);
        Player killer = player(DEN);
        Npc boss = npc(DEN);
        fight(victim, boss);

        assertTrue(killer.getCombat().checkMultiCombat(victim));

        fight(killer, victim);
        assertFalse(boss.getCombat().checkMultiCombat(victim));
        assertFalse(victim.getCombat().checkMultiCombat(boss));
        assertTrue(victim.getCombat().checkMultiCombat(killer));
        assertTrue(killer.getCombat().checkMultiCombat(victim));
    }

    @Test void aPlayerWhoIsTakenOverFightsBack() {
        Player victim = player(DEN);
        Player killer = player(DEN);
        Npc boss = npc(DEN);
        when(victim.isAlive()).thenReturn(true);
        when(killer.isAlive()).thenReturn(true);
        when(boss.isAlive()).thenReturn(true);
        when(victim.getControllers().checkCombat(any())).thenReturn(true);
        ActionQueue actions = mock(ActionQueue.class);
        when(actions.contains(CombatAction.class)).thenReturn(true);
        doReturn(actions).when(victim).getActions();
        PlayerCombatContext combat = spy(victim.getCombat());
        doNothing().when(combat).onNextDefence(any(), any());
        doReturn(combat).when(victim).getCombat();
        fight(victim, boss);
        combat.setTarget(boss);

        fight(killer, victim);
        CombatDamage damage = mock(CombatDamage.class);
        when(damage.getAttacker()).thenReturn(killer);
        when(damage.getVictim()).thenReturn(victim);
        new CombatDamageAction(damage, null, false).run();

        assertSame(killer, combat.getTarget());
    }

    @Test void aThirdPlayerCannotJoinTheFightOfTwo() {
        Player victim = player(DEN);
        Player killer = player(DEN);
        Player third = player(DEN);
        fight(victim, npc(DEN));
        fight(killer, victim);

        assertFalse(third.getCombat().checkMultiCombat(victim));
        assertFalse(third.getCombat().checkMultiCombat(killer));
    }

    @Test void aSecondPlayerCannotAttackTheBossOfAnother() {
        Npc boss = npc(DEN);
        fight(player(DEN), boss);

        assertFalse(player(DEN).getCombat().checkMultiCombat(boss));
    }

    @Test void aSecondMonsterCannotTakeThePlaceOfTheFirst() {
        Player victim = player(DEN);
        fight(victim, npc(DEN));

        assertFalse(npc(DEN).getCombat().checkMultiCombat(victim));
    }

    @Test void aHelperAndItsBossCountAsOneOpponent() {
        Player victim = player(DEN);
        Npc boss = npc(DEN);
        Npc helper = helperOf(boss);
        fight(victim, boss);

        assertTrue(helper.getCombat().checkMultiCombat(victim));
        assertTrue(victim.getCombat().checkMultiCombat(helper));

        fight(victim, helper);
        assertTrue(victim.getCombat().checkMultiCombat(boss));

        Player killer = player(DEN);
        assertTrue(killer.getCombat().checkMultiCombat(victim));
        fight(killer, victim);
        assertFalse(helper.getCombat().checkMultiCombat(victim));
    }

    @Test void plainSingleCombatProtectsAPlayerWhoFightsAMonster() {
        Player victim = player(SINGLE);
        fight(victim, npc(SINGLE));

        assertFalse(player(SINGLE).getCombat().checkMultiCombat(victim));
    }

    @Test void bothPlayersHaveToStandInTheArea() {
        Player victim = player(DEN);
        fight(victim, npc(DEN));

        assertFalse(player(SINGLE).getCombat().checkMultiCombat(victim));
    }

    /**
     * Makes two mobs each other's current opponent, as a committed attack does.
     */
    private static void fight(Mob first, Mob second) {
        first.getCombat().setLastCombatWith(second);
        first.getCombat().resetCombatTimer();
        second.getCombat().setLastCombatWith(first);
        second.getCombat().resetCombatTimer();
    }

    private Player player(Position position) {
        Player player = mock(Player.class, RETURNS_DEEP_STUBS);
        place(player, position);
        PlayerCombatContext combat = new PlayerCombatContext(player);
        doReturn(combat).when(player).getCombat();
        return player;
    }

    private Npc npc(Position position) {
        return npc(mock(Npc.class, RETURNS_DEEP_STUBS), position);
    }

    private Npc helperOf(Npc boss) {
        Npc helper = mock(Npc.class, withSettings().extraInterfaces(CombatCompanion.class)
                .defaultAnswer(RETURNS_DEEP_STUBS));
        doReturn(boss).when((CombatCompanion) helper).getLeader();
        return npc(helper, DEN);
    }

    private Npc npc(Npc npc, Position position) {
        place(npc, position);
        NpcCombatContext combat = new NpcCombatContext(npc);
        doReturn(combat).when(npc).getCombat();
        return npc;
    }

    private void place(Mob mob, Position position) {
        when(mob.getWorld()).thenReturn(world);
        when(mob.getPosition()).thenReturn(position);
        MobReferenceFixtures.register(mob, slot++);
    }
}
