package io.luna.game.model.def;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.luna.util.parser.impl.NpcCombatDefinitionFileParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the optional venom fields of the NPC combat data.
 *
 * @author cbartram
 */
class NpcCombatVenomDefinitionTest {

    private static final Path DATA = Path.of("data/game/def/npcs/npc_combat.jsonc");

    private static NpcCombatDefinition definition(int id) throws Exception {
        try (var reader = Files.newBufferedReader(DATA)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                JsonObject token = element.getAsJsonObject();
                if (token.has("id") && token.get("id").getAsInt() == id) {
                    return new NpcCombatDefinitionFileParser().convert(token);
                }
            }
        }
        throw new AssertionError("No combat data for NPC " + id);
    }

    private static JsonObject template(boolean immunePoison) throws Exception {
        try (var reader = Files.newBufferedReader(DATA)) {
            JsonObject token = JsonParser.parseReader(reader).getAsJsonArray().get(0).getAsJsonObject();
            token.remove("immune_venom");
            token.addProperty("immune_poison", immunePoison);
            return token;
        }
    }

    private static NpcCombatDefinition convert(JsonObject token) {
        return new NpcCombatDefinitionFileParser().convert(token);
    }

    @Test
    void venomImmunityFollowsPoisonImmunityUnlessTheDataNamesIt() throws Exception {
        assertTrue(convert(template(true)).isImmuneVenom());
        assertFalse(convert(template(false)).isImmuneVenom());

        JsonObject venomOnly = template(false);
        venomOnly.addProperty("immune_venom", true);
        assertTrue(convert(venomOnly).isImmuneVenom());
        assertFalse(convert(venomOnly).isImmunePoison());

        JsonObject poisonOnly = template(true);
        poisonOnly.addProperty("immune_venom", false);
        assertFalse(convert(poisonOnly).isImmuneVenom());
        assertTrue(convert(poisonOnly).isImmunePoison());
    }

    @Test
    void venomousNpcsAreNamedByTheData() throws Exception {
        assertFalse(convert(template(false)).isVenomous());
        assertEquals(0, convert(template(false)).getVenomChance());

        JsonObject token = template(false);
        token.addProperty("venomous", true);
        token.addProperty("venom_chance", 25);
        assertTrue(convert(token).isVenomous());
        assertEquals(25, convert(token).getVenomChance());
    }

    @Test
    void chanceNeedsAVenomousNpcAndAPercentage() throws Exception {
        JsonObject harmless = template(false);
        harmless.addProperty("venom_chance", 25);
        assertThrows(IllegalArgumentException.class, () -> convert(harmless));
        for (int invalid : new int[]{-1, 101}) {
            JsonObject token = template(false);
            token.addProperty("venomous", true);
            token.addProperty("venom_chance", invalid);
            assertThrows(IllegalArgumentException.class, () -> convert(token), "chance " + invalid);
        }
    }

    @Test
    void bossesThatOnlyPoisonHurtsAreImmuneToVenomAlone() throws Exception {
        // Kalphite Queen, TzTok-Jad, the Dagannoth Kings, Chaos Elemental and Giant Mole.
        for (int id : new int[]{1158, 1160, 2745, 2881, 2882, 2883, 3200, 3340}) {
            assertTrue(definition(id).isImmuneVenom(), "NPC " + id);
            assertFalse(definition(id).isImmunePoison(), "NPC " + id);
        }
        assertFalse(definition(50).isImmuneVenom(), "the King Black Dragon takes venom");
    }
}
