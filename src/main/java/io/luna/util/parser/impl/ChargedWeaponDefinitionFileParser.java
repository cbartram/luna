package io.luna.util.parser.impl;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.luna.game.model.def.AmmoDefinition;
import io.luna.game.model.def.ChargedWeaponDefinition;
import io.luna.game.model.def.ChargedWeaponDefinition.Hold;
import io.luna.game.model.def.ItemDefinition;
import io.luna.util.GsonUtils;
import io.luna.util.parser.JsonFileParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;

import static org.apache.logging.log4j.util.Unbox.box;

/**
 * Parses the weapons that hold charges. Bad data throws from {@link #onCompleted(ImmutableList)}, so this parser has to
 * run on the startup thread for a mistake to stop the server, after the cache decoders because it looks up items, and
 * after the ammunition definitions, which the items of an ammunition hold are checked against.
 *
 * @author cbartram
 */
public final class ChargedWeaponDefinitionFileParser extends JsonFileParser<JsonObject> {

    /**
     * The logger.
     */
    private static final Logger logger = LogManager.getLogger();

    /**
     * The degradable equipment file, whose items can not hold charges.
     */
    private final Path degradablePath;

    /**
     * Creates a new {@link ChargedWeaponDefinitionFileParser}.
     */
    public ChargedWeaponDefinitionFileParser() {
        this(Paths.get("data", "game", "def", "equipment", "charged_weapons.jsonc"),
                Paths.get("data", "game", "def", "equipment", "degradable.jsonc"));
    }

    /**
     * Creates a new {@link ChargedWeaponDefinitionFileParser} that reads other files.
     *
     * @param path The charged weapons file.
     * @param degradablePath The degradable equipment file.
     */
    public ChargedWeaponDefinitionFileParser(Path path, Path degradablePath) {
        super(path);
        this.degradablePath = degradablePath;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Every element has to be an object. This is checked here, because a failure while converting a single element is
     * only logged.
     */
    @Override
    public JsonArray newParser(BufferedReader reader) {
        JsonArray entries = super.newParser(reader);
        for (int index = 0; index < entries.size(); index++) {
            check(entries.get(index).isJsonObject(), "Charged weapon entry " + (index + 1), "it is not an object");
        }
        return entries;
    }

    @Override
    public JsonObject convert(JsonObject token) {
        return token;
    }

    @Override
    public void onCompleted(ImmutableList<JsonObject> tokenObjects) {
        Set<Integer> degradable = readDegradableIds();
        Set<Integer> taken = new HashSet<>();
        List<ChargedWeaponDefinition> definitions = new ArrayList<>();
        for (int index = 0; index < tokenObjects.size(); index++) {
            JsonObject token = tokenObjects.get(index);
            String entry = "Charged weapon entry " + (index + 1) + " (empty_id " + token.get("empty_id") +
                    ", charged_id " + token.get("charged_id") + ")";
            ChargedWeaponDefinition def = read(token, entry);
            for (int id : ImmutableSet.of(def.emptyId(), def.chargedId())) {
                check(taken.add(id), entry, "id " + id + " is in another entry too");
                check(!degradable.contains(id), entry, "id " + id + " is also in degradable.jsonc");
            }
            if (isInCache(def, entry)) {
                checkAmmunition(def, entry);
                definitions.add(def);
            }
        }
        ChargedWeaponDefinition.loadAll(definitions);
        logger.debug("Loaded {} charged weapon definitions!", box(definitions.size()));
    }

    /**
     * Reads and validates one entry.
     */
    private ChargedWeaponDefinition read(JsonObject token, String entry) {
        int emptyId = readInt(token, "empty_id", entry);
        int chargedId = readInt(token, "charged_id", entry);
        OptionalInt checkOption = readOption(token, "check_option", entry);
        OptionalInt unchargeOption = readOption(token, "uncharge_option", entry);
        check(!checkOption.equals(OptionalInt.of(5)), entry,
                "check_option is 5, but slot 5 of the item menu always arrives as a drop, so it has to be 1 to 4");

        JsonArray holdArray = readArray(token, "holds", entry);
        check(!holdArray.isEmpty(), entry, "it has no holds");

        Set<Integer> accepted = new HashSet<>();
        ImmutableList.Builder<Hold> holds = ImmutableList.builder();
        boolean hasAmmoHold = false;
        for (JsonElement element : holdArray) {
            check(element.isJsonObject(), entry, "a hold is not an object");
            JsonObject hold = element.getAsJsonObject();
            JsonElement nameElement = require(hold, "name", entry);
            check(nameElement.isJsonPrimitive(), entry, "\"name\" is not a text");
            String name = nameElement.getAsString();
            String holdName = "hold \"" + name + "\"";

            check(hold.has("items"), entry, holdName + " has no items");
            JsonArray itemArray = readArray(hold, "items", entry);
            check(!itemArray.isEmpty(), entry, holdName + " has no items");
            Set<Integer> items = new HashSet<>();
            itemArray.forEach(item -> items.add(toInt(item, "items", entry)));
            for (int item : items) {
                check(accepted.add(item), entry, "item " + item + " is in two holds");
            }

            int capacity = readInt(hold, "capacity", entry);
            int perUse = hold.has("per_use") ? readInt(hold, "per_use", entry) : 1;
            double useChance = hold.has("use_chance") ?
                    toNumber(hold.get("use_chance"), "use_chance", entry).doubleValue() : 1.0;
            check(capacity >= 1, entry, holdName + " has a capacity below 1");
            check(perUse >= 1, entry, holdName + " has a per_use below 1");
            int activation = hold.has("activation") ? readInt(hold, "activation", entry) : 0;
            check(activation >= 0 && activation < capacity, entry,
                    holdName + " needs an activation of at least 0 and below its capacity");
            check(useChance > 0 && useChance <= 1, entry, holdName + " needs a use_chance above 0 and at most 1");
            boolean ammo = readFlag(hold, "ammo", entry);
            if (ammo) {
                check(!hasAmmoHold, entry, "two holds are marked as \"ammo\"");
                check(perUse == 1, entry, holdName + " is \"ammo\" and needs a per_use of 1, as one shot fires one item");
                check(activation == 0, entry, holdName + " is \"ammo\" and can not have an activation");
                hasAmmoHold = true;
            }
            holds.add(new Hold(name, ImmutableSet.copyOf(items), capacity, perUse, useChance, ammo, activation));
        }
        return new ChargedWeaponDefinition(emptyId, chargedId, checkOption, unchargeOption, holds.build(),
                readFlag(token, "uncharge_destroys", entry));
    }

    /**
     * Reads a true or false value, which is false when it is missing.
     */
    private boolean readFlag(JsonObject object, String key, String entry) {
        if (!object.has(key)) {
            return false;
        }
        JsonElement flag = object.get(key);
        check(flag.isJsonPrimitive() && flag.getAsJsonPrimitive().isBoolean(), entry,
                "\"" + key + "\" is not true or false");
        return flag.getAsBoolean();
    }

    private OptionalInt readOption(JsonObject token, String key, String entry) {
        if (!token.has(key)) {
            return OptionalInt.empty();
        }
        int option = readInt(token, key, entry);
        check(option >= 1 && option <= 5, entry, key + " is " + option + " and has to be 1 to 5");
        return OptionalInt.of(option);
    }

    /**
     * Returns whether the cache has the weapon and everything that it holds, and logs what is missing.
     */
    private boolean isInCache(ChargedWeaponDefinition def, String entry) {
        Set<Integer> ids = new HashSet<>();
        ids.add(def.emptyId());
        ids.add(def.chargedId());
        def.holds().forEach(hold -> ids.addAll(hold.items()));
        for (int id : ids) {
            if (!ItemDefinition.isIdValid(id) || ItemDefinition.ALL.get(id).isEmpty()) {
                logger.error("{} is skipped, the cache does not have item {}.", entry, box(id));
                return false;
            }
        }
        return true;
    }

    /**
     * Refuses an ammunition hold with an item that can not be fired, going by the loaded ammunition definitions.
     */
    private void checkAmmunition(ChargedWeaponDefinition def, String entry) {
        def.ammoHold().ifPresent(hold -> {
            for (int id : hold.items()) {
                check(AmmoDefinition.NO_AMMO_WEAPONS.containsKey(id) ||
                                AmmoDefinition.AMMO_REQUIRING_WEAPONS.containsKey(id), entry,
                        "item " + id + " in hold \"" + hold.name() + "\" is \"ammo\" but is not ammunition in ammo.jsonc");
            }
        });
    }

    private Set<Integer> readDegradableIds() {
        Set<Integer> ids = new HashSet<>();
        try (Reader reader = Files.newBufferedReader(degradablePath)) {
            for (JsonElement set : GsonUtils.GSON.fromJson(reader, JsonArray.class)) {
                for (JsonElement item : set.getAsJsonObject().getAsJsonArray("items")) {
                    JsonObject stage = item.getAsJsonObject();
                    ids.add(stage.get("id").getAsInt());
                    // An item can turn into one that has no stage of its own, such as a broken Barrows piece.
                    int nextId = stage.get("next_id").getAsInt();
                    if (nextId != -1) {
                        ids.add(nextId);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ids;
    }

    private static JsonElement require(JsonObject object, String key, String entry) {
        check(object.has(key), entry, "\"" + key + "\" is missing");
        return object.get(key);
    }

    private static int readInt(JsonObject object, String key, String entry) {
        return toInt(require(object, key, entry), key, entry);
    }

    private static JsonArray readArray(JsonObject object, String key, String entry) {
        JsonElement element = require(object, key, entry);
        check(element.isJsonArray(), entry, "\"" + key + "\" is not a list");
        return element.getAsJsonArray();
    }

    /**
     * Reads a whole number that fits into an {@code int}.
     */
    private static int toInt(JsonElement element, String key, String entry) {
        BigDecimal number = toNumber(element, key, entry);
        try {
            return number.intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalStateException(
                    entry + ": \"" + key + "\" is " + number + " and has to be a whole number that fits an int.", e);
        }
    }

    private static BigDecimal toNumber(JsonElement element, String key, String entry) {
        check(element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber(), entry,
                "\"" + key + "\" is not a number");
        return element.getAsBigDecimal();
    }

    private static void check(boolean valid, String entry, String problem) {
        if (!valid) {
            throw new IllegalStateException(entry + ": " + problem + ".");
        }
    }
}
