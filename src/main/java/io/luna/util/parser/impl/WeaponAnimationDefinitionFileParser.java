package io.luna.util.parser.impl;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.luna.game.model.def.WeaponAnimationDefinition;
import io.luna.game.model.def.WeaponModelDefinition;
import io.luna.game.model.mob.combat.CombatStyle;
import io.luna.util.GsonUtils;
import io.luna.util.parser.JsonFileParser;
import kotlin.Pair;

import java.nio.file.Paths;
import java.util.EnumMap;

/**
 * A {@link JsonFileParser} implementation that loads weapon animation definitions from the {@code weapon_animations.jsonc}
 * equipment definition file.
 *
 * @author lare96
 */
public final class WeaponAnimationDefinitionFileParser extends JsonFileParser<WeaponAnimationDefinition> {

    /**
     * Creates a new {@link WeaponAnimationDefinitionFileParser}.
     */
    public WeaponAnimationDefinitionFileParser() {
        super(Paths.get("data", "game", "def", "equipment", "weapon_animations.jsonc"));
    }

    @Override
    public WeaponAnimationDefinition convert(JsonObject token) {
        ImmutableSet<Integer> ids = ImmutableSet.copyOf(GsonUtils.getAsType(token.get("ids"), Integer[].class));
        EnumMap<CombatStyle, Pair<Integer, Integer>> styles = new EnumMap<>(CombatStyle.class);

        JsonArray stylesJson = token.get("styles").getAsJsonArray();
        for (JsonElement element : stylesJson) {
            JsonObject obj = element.getAsJsonObject();
            CombatStyle type = CombatStyle.valueOf(obj.get("type").getAsString());
            int attack = readAnimation(obj, "attack");
            int defend = readAnimation(obj, "defend");

            styles.put(type, new Pair<>(attack, defend));
        }

        WeaponModelDefinition model = token.has("model") ? readMovement(token.getAsJsonObject("model")) : null;
        return new WeaponAnimationDefinition(ids, styles, model);
    }

    /**
     * Reads the movement animations of a weapon, each by its own number or by its Old School one.
     */
    private WeaponModelDefinition readMovement(JsonObject model) {
        return new WeaponModelDefinition(readAnimation(model, "standing"), readAnimation(model, "walking"),
                readAnimation(model, "running"));
    }

    /**
     * Reads the animation {@code name}. An imported one is named {@code old_school_<name>} with its Old School number,
     * because its number in the cache depends on the import.
     */
    private int readAnimation(JsonObject token, String name) {
        String imported = "old_school_" + name;
        return token.has(imported) ? ImportedNpcs.animation(token.get(imported).getAsInt()) : token.get(name).getAsInt();
    }

    @Override
    public void onCompleted(ImmutableList<WeaponAnimationDefinition> tokenObjects) {
        WeaponAnimationDefinition.load(tokenObjects);
    }
}
