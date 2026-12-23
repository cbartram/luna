package io.luna.util.parser.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the attack styles in the production weapon type data.
 *
 * @author cbartram
 */
final class WeaponTypeDefinitionFileParserTest {

    /**
     * The client highlights the style button whose number the server sends, and every weapon interface of the cache
     * numbers its buttons from 0 without gaps. Weapon types that share an interface share its buttons too.
     */
    @Test
    void stylesHighlightTheirOwnButton() throws IOException {
        Map<Integer, Integer> configs = new HashMap<>();
        Path path = Path.of("data", "game", "def", "equipment", "weapon_type_data.jsonc");
        try (var reader = Files.newBufferedReader(path)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                int expected = 0;
                for (JsonElement style : element.getAsJsonObject().getAsJsonArray("styles")) {
                    var token = style.getAsJsonObject();
                    String type = token.get("type").getAsString();
                    int config = token.get("config").getAsInt();
                    assertEquals(expected++, config, type);
                    Integer other = configs.put(token.get("button").getAsInt(), config);
                    assertTrue(other == null || other == config, type + " shares its button with another weapon type");
                }
            }
        }
        assertFalse(configs.isEmpty());
    }
}
