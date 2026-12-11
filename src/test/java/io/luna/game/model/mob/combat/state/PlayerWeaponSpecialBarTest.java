package io.luna.game.model.mob.combat.state;

import io.luna.game.model.def.VarpDefinition;
import io.luna.game.model.def.WeaponSpecialBarDefinition;
import io.luna.game.model.def.WeaponTypeDefinition;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.varp.Varp;
import io.luna.net.msg.GameMessageWriter;
import io.luna.net.msg.out.WidgetPositionMessageWriter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Checks that the special attack energy reaches the client through its varp, with or without a special bar.
 */
final class PlayerWeaponSpecialBarTest {

    /** Everything sent to the client, varps and other messages, in order. */
    private final List<Object> sent = new ArrayList<>();
    private WeaponTypeDefinition typeDef;
    private PlayerWeaponSpecialBar bar;

    @BeforeAll
    static void defineTheEnergyVarp() {
        // the cache defines it on a real server; a varp is only valid once defined
        if (VarpDefinition.ALL.get(PlayerWeaponSpecialBar.SPECIAL_ENERGY_VARP).isEmpty()) {
            VarpDefinition.ALL.storeDefinition(new VarpDefinition(PlayerWeaponSpecialBar.SPECIAL_ENERGY_VARP, 0));
        }
    }

    @BeforeEach
    void initialize() {
        Player player = mock(Player.class);
        doAnswer(call -> sent.add(call.getArgument(0))).when(player).queue(any(GameMessageWriter.class));
        doAnswer(call -> sent.add(call.getArgument(0))).when(player).sendVarp(any(Varp.class));
        PlayerCombatContext combat = mock(PlayerCombatContext.class);
        PlayerCombatWeapon weapon = mock(PlayerCombatWeapon.class);
        typeDef = mock(WeaponTypeDefinition.class);
        when(combat.getWeapon()).thenReturn(weapon);
        when(weapon.getTypeDef()).thenReturn(typeDef);
        bar = new PlayerWeaponSpecialBar(player, combat);
    }

    @Test
    void updateSendsTheEnergyInTenthsOfAPercentBeforeTheMeter() {
        when(typeDef.getSpecial()).thenReturn(new WeaponSpecialBarDefinition(7549, 7561));
        bar.setEnergy(75);

        assertTrue(bar.update());
        assertEnergyVarps(750);
        assertTrue(sent.getFirst() instanceof Varp);
        assertEquals(10, sent.stream().filter(WidgetPositionMessageWriter.class::isInstance).count());
        assertEquals(11, sent.size());
    }

    @Test
    void theEnergyIsSentWhileTheWeaponHasNoSpecialBar() {
        when(typeDef.getSpecial()).thenReturn(null);
        bar.setEnergy(40);

        assertFalse(bar.update());
        assertEnergyVarps(400);
        assertEquals(1, sent.size());
    }

    @Test
    void sendEnergySendsOnlyTheVarp() {
        bar.setEnergy(30);

        bar.sendEnergy();
        assertEnergyVarps(300);
        assertEquals(1, sent.size());
    }

    @Test
    void restoringSendsTheClampedEnergy() {
        when(typeDef.getSpecial()).thenReturn(null);
        bar.setEnergy(95);

        bar.restore(10);
        assertEnergyVarps(1000);
        assertEquals(100, bar.getEnergy());
    }

    private void assertEnergyVarps(int... values) {
        List<Integer> energy = sent.stream()
                .filter(Varp.class::isInstance)
                .map(Varp.class::cast)
                .filter(varp -> varp.getId() == PlayerWeaponSpecialBar.SPECIAL_ENERGY_VARP)
                .map(Varp::getValue)
                .toList();
        assertEquals(java.util.Arrays.stream(values).boxed().toList(), energy);
    }
}
