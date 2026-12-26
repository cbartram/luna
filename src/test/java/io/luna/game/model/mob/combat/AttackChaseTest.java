package io.luna.game.model.mob.combat;

import io.luna.game.model.mob.combat.state.PlayerCombatContext;
import io.luna.game.model.mob.combat.CombatSpell;
import io.luna.game.model.def.CombatSpellDefinition;
import io.luna.game.event.impl.UseSpellEvent.MagicOnPlayerEvent;
import io.luna.game.event.impl.UseSpellEvent.MagicOnNpcEvent;
import api.bot.script.InventoryProductionFixtures;
import io.luna.game.action.ActionQueue;
import io.luna.game.event.impl.InteractableEvent;
import io.luna.game.event.impl.NpcClickEvent.AttackNpcEvent;
import io.luna.game.event.impl.PlayerClickEvent.PlayerFirstClickEvent;
import io.luna.game.model.EntityState;
import io.luna.game.model.EntityType;
import io.luna.game.model.Locatable;
import io.luna.game.model.Position;
import io.luna.game.model.collision.CollisionFlag;
import io.luna.game.model.collision.CollisionManager;
import io.luna.game.model.collision.CollisionView;
import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.PlayerContextMenuOption;
import io.luna.game.model.mob.PlayerRights;
import io.luna.game.model.mob.combat.attack.CombatAttack;
import io.luna.game.model.mob.interact.InteractionAction;
import io.luna.game.model.mob.interact.InteractionActionListener;
import io.luna.game.model.mob.interact.InteractionPolicy;
import io.luna.game.model.mob.interact.InteractionType;
import io.luna.game.model.mob.movement.WalkingNavigator;
import io.luna.game.model.mob.movement.WalkingQueue;
import io.luna.game.model.path.route.RouteStrategy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Verifies that one attack click chases a moving target until it is reached, lost, or proves unreachable.
 * <p>
 * The interaction, combat and navigation actions, the walking queue and the route finder are real. They run in the order
 * of a world tick, on open ground with optional blocked tiles, against a target that the test moves.
 *
 * @author cbartram
 */
class AttackChaseTest {

    @BeforeAll static void bindings() {
        InventoryProductionFixtures.INSTANCE.initializeCombat();
    }

    /**
     * An attacker, its target, and the ground between them.
     *
     * @author cbartram
     */
    private static final class Fixture {
        final Player player = mock(Player.class, RETURNS_DEEP_STUBS);
        final Mob target;
        final boolean pvp;
        final CombatAttack<Player> attack = mock(CombatAttack.class);
        final ActionQueue actions = new ActionQueue(player);
        final WalkingQueue walking;
        final Set<Position> blocked = new HashSet<>();
        final List<String> messages = new ArrayList<>();
        InteractionPolicy policy = InteractionPolicy.STANDARD_SIZE;
        Position position = new Position(3200, 3200);
        Position targetPosition;
        Mob combatTarget;
        boolean preparesAttack = true;
        int spellId = -1;
        int listenerCalls;
        int swings;
        long tick;
        long readyTick;

        Fixture(boolean pvp, int distance, boolean run) {
            this.pvp = pvp;
            target = pvp ? mock(Player.class, RETURNS_DEEP_STUBS) : mock(Npc.class, RETURNS_DEEP_STUBS);
            targetPosition = position.translate(distance, 0);

            doReturn(EntityType.PLAYER).when(player).getType();
            doReturn(RouteStrategy.NORMAL).when(player).getRouteStrategy();
            doReturn(PlayerRights.ADMINISTRATOR).when(player).getRights();
            when(player.asPlr()).thenReturn(player);
            when(player.isAlive()).thenReturn(true);
            when(player.size()).thenReturn(1);
            when(player.sizeX()).thenReturn(1);
            when(player.sizeY()).thenReturn(1);
            when(player.getPosition()).thenAnswer(call -> position);
            when(player.abs()).thenAnswer(call -> position);
            when(player.getZ()).thenReturn(0);
            when(player.getDynamicMap()).thenReturn(null);
            when(player.getActions()).thenReturn(actions);
            when(player.isWithinDistance(eq(target), anyInt())).thenAnswer(call ->
                    position.isWithinDistance(targetPosition, call.<Integer>getArgument(1)));
            when(player.getContextMenu().contains(PlayerContextMenuOption.ATTACK)).thenReturn(pvp);
            when(player.getService().getGameExecutor()).thenReturn(Runnable::run);
            when(player.getWorld().getCurrentTick()).thenAnswer(call -> tick);
            doAnswer(call -> position = call.getArgument(0)).when(player).setPosition(any());
            doAnswer(call -> {
                actions.submit(call.getArgument(0));
                return null;
            }).when(player).submitAction(any());
            doAnswer(call -> messages.add(call.getArgument(0).toString())).when(player).sendMessage(any());
            doCallRealMethod().when(player).ifPlayer(any());

            when(target.getPosition()).thenAnswer(call -> targetPosition);
            when(target.abs()).thenAnswer(call -> targetPosition);
            when(target.isAlive()).thenReturn(true);
            when(target.getState()).thenReturn(EntityState.ACTIVE);
            when(target.size()).thenReturn(1);
            when(target.sizeX()).thenReturn(1);
            when(target.sizeY()).thenReturn(1);
            when(target.getCombat().isAttackable()).thenReturn(true);

            CollisionManager collision = player.getWorld().getCollisionManager();
            CollisionView view = mock(CollisionView.class, withSettings().stubOnly());
            when(view.get(anyInt(), anyInt(), anyInt())).thenAnswer(call ->
                    blocked.contains(new Position(call.getArgument(0), call.getArgument(1))) ? CollisionFlag.LOC : 0);
            when(collision.view(anyBoolean())).thenReturn(view);
            when(collision.traversable(any(), any(), any(), anyInt(), any())).thenAnswer(call ->
                    !blocked.contains(call.<Position>getArgument(0).translate(1, call.getArgument(2))));
            when(collision.reached(any(), any(), any())).thenAnswer(call -> {
                Position from = call.<Locatable>getArgument(0).abs();
                Position to = call.<Locatable>getArgument(1).abs();
                InteractionPolicy reach = call.getArgument(2);
                if (reach.getType() == InteractionType.LINE_OF_SIGHT) {
                    return from.isWithinDistance(to, reach.getDistance());
                }
                return !blocked.contains(from) &&
                        Math.abs(from.getX() - to.getX()) + Math.abs(from.getY() - to.getY()) == 1;
            });

            walking = new WalkingQueue(player);
            walking.setRunning(run);
            when(player.getWalking()).thenReturn(walking);
            WalkingNavigator navigator = new WalkingNavigator(player);
            when(player.getNavigator()).thenReturn(navigator);

            var combat = player.getCombat();
            doReturn(null).when(combat).getLastCombatWith();
            doReturn(null).when(combat).getAutoRetaliateTarget();
            doReturn(attack).when(combat).getNextAttack(any());
            doAnswer(call -> preparesAttack ? attack : null).when(combat).getFirstAttack();
            doReturn(true).when(combat).onCombatProcess(anyBoolean());
            doReturn(true).when(combat).canAttackCurrentTarget();
            doReturn(true).when(combat).checkMultiCombat(any());
            doAnswer(call -> tick >= readyTick).when(combat).isAttackReady();
            doAnswer(call -> combatTarget).when(combat).getTarget();
            doAnswer(call -> {
                combatTarget = call.getArgument(0);
                return null;
            }).when(combat).setTarget(any());
            doAnswer(call -> {
                combatTarget = call.getArgument(0);
                actions.submitIfAbsent(new CombatAction(player));
                return null;
            }).when(combat).attack(any());
            when(attack.getVictim()).thenReturn(target);
            when(attack.getInteractionPolicy()).thenAnswer(call -> policy);
            doAnswer(call -> {
                swings++;
                readyTick = tick + 4;
                return null;
            }).when(attack).apply();
        }

        /**
         * Turns the clicks into casts of Wind Strike, which attacks from ten tiles away.
         */
        void castSpells() {
            var spell = CombatSpellDefinition.getSpells().get(CombatSpell.WIND_STRIKE);
            spellId = spell.id();
            policy = new InteractionPolicy(InteractionType.LINE_OF_SIGHT, 10);
            when(player.getSpellbook()).thenReturn(spell.getSpellbook());
            when(player.getCombat().isAttackable()).thenReturn(true);
        }

        /**
         * Sends an attack click. The client first queues its own route to the tile the NPC stands on at that moment.
         */
        void click() {
            if (!pvp) {
                walking.replacePath(new ArrayDeque<>(List.of(targetPosition.translate(-1, 0))));
            }
            attack();
        }

        void attack() {
            InteractableEvent event;
            if (spellId != -1) {
                event = pvp ? new MagicOnPlayerEvent(player, spellId, (Player) target) :
                        new MagicOnNpcEvent(player, spellId, (Npc) target);
            } else {
                event = pvp ? new PlayerFirstClickEvent(player, (Player) target) :
                        new AttackNpcEvent(player, (Npc) target);
            }
            var listener = new InteractionActionListener(policy, () -> {
                listenerCalls++;
                if (preparesAttack) {
                    player.getCombat().attack(target);
                }
            });
            player.submitAction(new InteractionAction(player, List.of(listener), target, event));
        }

        /**
         * Runs one turn, in which the target moves east before the player acts.
         */
        void turn(int targetSteps) {
            targetPosition = targetPosition.translate(targetSteps, 0);
            actions.process();
            walking.process();
            actions.processAfterMovement();
            actions.normalize();
            tick++;
        }

        int gap() {
            return position.computeLongestDistance(targetPosition);
        }
    }

    @Test void runningPlayerCatchesAnNpcThatKeepsWalkingAway() {
        Fixture f = new Fixture(false, 10, true);
        f.click();
        for (int tick = 0; tick < 12; tick++) f.turn(1);
        assertTrue(f.swings > 0, "gap " + f.gap());
        assertEquals(List.of(), f.messages);
    }

    @Test void walkingPlayerCatchesAnNpcThatStrollsMoreOftenThanTheOldRerouteLimit() {
        Fixture f = new Fixture(false, 10, false);
        f.click();
        for (int tick = 0; tick < 24; tick++) f.turn(tick % 2);
        assertTrue(f.swings > 0, "gap " + f.gap());
        assertEquals(List.of(), f.messages);
    }

    @Test void equallyFastTargetIsFollowedWithoutLosingGroundOrGivingUp() {
        for (boolean pvp : List.of(false, true)) {
            Fixture f = new Fixture(pvp, 6, true);
            f.click();
            for (int tick = 0; tick < 100; tick++) f.turn(2);
            assertEquals(6, f.gap(), "pvp=" + pvp);
            assertSame(f.target, f.combatTarget);
            assertEquals(List.of(), f.messages);
        }
    }

    @Test void clickingEveryTickDoesNotHoldThePlayerBack() {
        for (boolean pvp : List.of(false, true)) {
            Fixture f = new Fixture(pvp, 7, true);
            for (int tick = 0; tick < 3; tick++) {
                f.click();
                f.turn(0);
            }
            assertEquals(1, f.gap(), "pvp=" + pvp);
            assertEquals(1, f.swings);
        }
    }

    @Test void targetLeavingMeleeReachIsFollowedInTheSameTick() {
        Fixture f = new Fixture(true, 1, true);
        f.click();
        f.turn(0);
        assertEquals(1, f.swings);
        for (int tick = 0; tick < 20; tick++) {
            f.turn(2);
            assertEquals(1, f.gap());
        }
        assertTrue(f.swings >= 5, "swings " + f.swings);
    }

    @Test void targetOutsideViewingDistanceIsStillChasedUntilCombatGivesUp() {
        for (InteractionPolicy policy : List.of(InteractionPolicy.STANDARD_SIZE,
                new InteractionPolicy(InteractionType.LINE_OF_SIGHT, 7))) {
            Fixture f = new Fixture(true, 18, true);
            f.policy = policy;
            f.click();
            for (int tick = 0; tick < 12; tick++) f.turn(0);
            assertTrue(f.swings > 0, "gap " + f.gap());
        }
        Fixture f = new Fixture(true, CombatAction.MAX_PURSUIT_DISTANCE + 1, true);
        f.click();
        f.turn(0);
        assertNull(f.combatTarget);
        assertTrue(f.walking.isEmpty());
    }

    @Test void enclosedNpcThatWandersIsGivenUpAfterAWhile() {
        Fixture f = new Fixture(false, 10, true);
        int x = f.targetPosition.getX();
        int y = f.targetPosition.getY();
        // A pen seven tiles wide around the row the NPC paces along.
        for (int offset = -4; offset <= 4; offset++) {
            f.blocked.add(new Position(x + offset, y - 1));
            f.blocked.add(new Position(x + offset, y + 1));
        }
        f.blocked.add(new Position(x - 4, y));
        f.blocked.add(new Position(x + 4, y));
        f.attack();
        int turns = 0;
        while (f.messages.isEmpty() && turns < 200) {
            f.turn(turns % 12 < 3 ? 1 : turns % 12 >= 6 && turns % 12 < 9 ? -1 : 0);
            turns++;
        }
        assertEquals(List.of("I can't reach that!"), f.messages);
        assertTrue(turns >= 30 && turns <= 40, "gave up after " + turns);
        assertNull(f.combatTarget);
        assertEquals(0, f.swings);
    }

    @Test void ctrlClickSpeedLastsForTheChase() {
        Fixture f = new Fixture(false, 11, false);
        f.click();
        f.walking.setInvertRun(true);
        for (int tick = 0; tick < 5; tick++) f.turn(0);
        assertEquals(1, f.gap());
        assertFalse(f.walking.isRunning());
        assertFalse(f.walking.isInvertRun());
    }

    @Test void ctrlClickDuringAChaseSpeedsItUp() {
        Fixture f = new Fixture(false, 13, false);
        f.click();
        f.turn(0);
        f.turn(0);
        assertEquals(11, f.gap());
        f.walking.replacePath(new ArrayDeque<>(List.of(f.targetPosition.translate(-1, 0))));
        f.walking.setInvertRun(true);
        f.attack();
        for (int tick = 0; tick < 5; tick++) f.turn(0);
        assertEquals(1, f.gap());
    }

    @Test void aNewRequestForgetsThatTheLastRouteWasIncomplete() {
        Fixture f = new Fixture(false, 10, true);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) f.blocked.add(f.targetPosition.translate(x, y));
        }
        f.attack();
        f.turn(0);
        assertTrue(f.player.getNavigator().isRouteIncomplete());
        f.player.getNavigator().cancel();
        assertFalse(f.player.getNavigator().isRouteIncomplete());
    }

    @Test void castOnAnNpcThatKeepsWalkingAwayIsFollowedUntilItReaches() {
        Fixture f = new Fixture(false, 16, true);
        f.castSpells();
        f.click();
        assertEquals(1, f.listenerCalls, "the cast goes to combat on the click");
        for (int tick = 0; tick < 20; tick++) f.turn(1);
        assertTrue(f.swings > 0, "gap " + f.gap());
        assertEquals(List.of(), f.messages);
    }

    @Test void castOnAFleeingPlayerIsFollowedUntilItReaches() {
        Fixture f = new Fixture(true, 16, true);
        f.castSpells();
        f.click();
        for (int tick = 0; tick < 20; tick++) f.turn(1);
        assertTrue(f.swings > 0, "gap " + f.gap());
        assertEquals(List.of(), f.messages);
    }

    @Test void castStopsAtSpellRange() {
        Fixture f = new Fixture(false, 14, true);
        f.castSpells();
        f.click();
        for (int tick = 0; tick < 10; tick++) f.turn(0);
        assertTrue(f.swings > 0);
        assertEquals(10, f.gap());
    }

    @Test void spellThatIsNoCombatSpellStillWaitsForReach() {
        Fixture f = new Fixture(false, 14, false);
        f.castSpells();
        // Low level alchemy is no combat spell.
        f.spellId = 1162;
        f.attack();
        for (int tick = 0; tick < 2; tick++) f.turn(0);
        assertEquals(0, f.listenerCalls);
        assertNull(f.combatTarget);
    }

    @Test void refusedCastDoesNotWalkThePlayerUpToTheTarget() {
        Fixture f = new Fixture(false, 16, true);
        f.castSpells();
        var combat = f.player.getCombat();
        doAnswer(call -> null).when(combat).attack(any());
        f.click();
        assertTrue(f.walking.isEmpty());
    }

    @Test void aCastThatIsWalkedAwayFromIsForgotten() {
        Player player = mock(Player.class, RETURNS_DEEP_STUBS);
        PlayerCombatContext combat = new PlayerCombatContext(player);
        combat.getMagic().setSelectedSpell(CombatSpell.WIND_STRIKE);
        combat.onCombatFinished();
        assertSame(CombatSpellDefinition.NONE, combat.getMagic().getSelectedSpell());
    }

    @Test void attackPacketThatPreparesNoAttackStillWaitsForReach() {
        Fixture f = new Fixture(false, 5, false);
        f.preparesAttack = false;
        f.click();
        for (int tick = 0; tick < 3; tick++) {
            f.turn(0);
            assertEquals(0, f.listenerCalls);
        }
        f.turn(0);
        assertEquals(1, f.listenerCalls);
        assertNull(f.combatTarget);
    }
}
