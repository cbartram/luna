package io.luna.game.model.item;

import api.bot.webwalk.TestCache;
import com.google.common.collect.ImmutableList;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import game.item.weaponPoison.PoisonableWeapon;
import io.luna.game.cache.Cache;
import io.luna.game.cache.codec.ItemDefinitionDecoder;
import io.luna.game.model.def.ItemDefinition;
import io.luna.util.GsonUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Holds the tradeable flags of the items to those of Old School. It only reads files of this repository.
 *
 * @author cbartram
 */
final class ItemTradeabilityTest {

    private static final Path DEFINITIONS = Path.of("data", "game", "def");

    /** The flags of items.jsonc. */
    private static final Map<Integer, Boolean> flags = new HashMap<>();

    /** The items that are untradeable in Old School. */
    private static final Set<Integer> untradeable = new HashSet<>();

    /** Luna's own flags, where they differ from Old School. */
    private static final Map<Integer, Boolean> exceptions = new HashMap<>();

    /** The item dump, by id. */
    private static final Map<Integer, JsonObject> dump = new HashMap<>();

    @BeforeAll
    static void readFiles() throws IOException {
        for (JsonElement element : read(DEFINITIONS.resolve("items.jsonc"))) {
            JsonObject item = element.getAsJsonObject();
            assertEquals(null, flags.put(item.get("id").getAsInt(), item.get("tradeable").getAsBoolean()),
                    "listed twice: " + item);
        }
        for (JsonElement element : read(DEFINITIONS.resolve("items/untradeable.jsonc"))) {
            untradeable.add(element.getAsInt());
        }
        for (JsonElement element : read(DEFINITIONS.resolve("items/tradeable_exceptions.jsonc"))) {
            JsonObject item = element.getAsJsonObject();
            assertFalse(item.get("reason").getAsString().isBlank(), "no reason: " + item);
            assertEquals(null, exceptions.put(item.get("id").getAsInt(), item.get("tradeable").getAsBoolean()),
                    "listed twice: " + item);
        }
        for (JsonElement element : read(Path.of("data", "dumps", "items.json"))) {
            JsonObject item = element.getAsJsonObject();
            dump.put(item.get("id").getAsInt(), item);
        }
    }

    private static JsonArray read(Path path) throws IOException {
        return GsonUtils.readAsType(path, JsonArray.class);
    }

    private static boolean isNote(JsonObject item) {
        return item.has("unnoted_id") && !item.get("unnoted_id").isJsonNull();
    }

    private static String name(int id) {
        return id + " " + dump.get(id).get("name").getAsString();
    }

    @Test
    void flagsAreThoseOfOldSchoolExceptForTheExceptions() {
        List<String> wrong = new ArrayList<>();
        flags.forEach((id, tradeable) -> {
            if (tradeable != exceptions.getOrDefault(id, !untradeable.contains(id))) {
                wrong.add(name(id));
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyExceptionDiffersFromOldSchool() {
        exceptions.forEach((id, tradeable) -> {
            assertTrue(flags.containsKey(id), "not an item: " + id);
            assertEquals(untradeable.contains(id), tradeable, "no difference: " + name(id));
        });
    }

    @Test
    void everyNamedItemIsListed() {
        List<String> missing = new ArrayList<>();
        dump.forEach((id, item) -> {
            if (!isNote(item) && !item.get("name").getAsString().equals("null") && !flags.containsKey(id)) {
                missing.add(name(id));
            }
        });
        assertEquals(List.of(), missing);
        assertEquals(List.of(), flags.keySet().stream().filter(id -> isNote(dump.get(id))).toList(),
                "a note takes the flag of its item");
    }

    /** Test fixtures load the dump, so it has the flags the server has. */
    @Test
    void theDumpHasTheSameFlags() {
        List<Integer> wrong = new ArrayList<>();
        dump.forEach((id, item) -> {
            int base = isNote(item) ? item.get("unnoted_id").getAsInt() : id;
            if (item.get("tradeable").getAsBoolean() != flags.getOrDefault(base, false)) {
                wrong.add(id);
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyNamedItemOfTheCacheIsListed() throws Exception {
        TestCache.INSTANCE.require377();
        ImmutableList.Builder<ItemDefinition> builder = ImmutableList.builder();
        try (Cache cache = new Cache()) {
            cache.open();
            new ItemDefinitionDecoder().decode(cache, builder);
        }
        List<String> wrong = new ArrayList<>();
        for (ItemDefinition item : builder.build()) {
            boolean listed = flags.containsKey(item.id());
            if (!item.getName().equals("null") && !listed || item.isTradeable() != flags.getOrDefault(item.id(), false)) {
                wrong.add(item.id() + " " + item.getName());
            }
        }
        assertEquals(List.of(), wrong);
    }

    /**
     * A Barrows piece can be traded when it is fully repaired or fully broken, and not while it is partly worn.
     */
    @Test
    void barrowsPiecesAreTradeableOnlyWhenRepairedOrBroken() {
        int[] repaired = {4708, 4710, 4712, 4714, 4716, 4718, 4720, 4722, 4724, 4726, 4728, 4730, 4732, 4734, 4736,
                4738, 4745, 4747, 4749, 4751, 4753, 4755, 4757, 4759};
        for (int piece = 0; piece < repaired.length; piece++) {
            String name = dump.get(repaired[piece]).get("name").getAsString();
            assertEquals(true, flags.get(repaired[piece]), name);
            // Each piece has five worn items in a row, at 100, 75, 50, 25 and 0 percent, and then a note.
            int worn = 4856 + 6 * piece;
            for (int step = 0; step < 5; step++) {
                int percent = 100 - 25 * step;
                // A worn name may be shorter, such as "top" for "robetop", so only the owner and the percent are compared.
                String wornName = dump.get(worn + step).get("name").getAsString();
                assertTrue(wornName.startsWith(name.substring(0, name.indexOf(' ') + 1))
                        && wornName.endsWith(" " + percent), name + " has no " + percent + " at " + (worn + step));
                assertEquals(percent == 0, flags.get(worn + step), name + " " + percent);
            }
        }
    }

    /**
     * Poison goes on and comes off again, so a poisoned weapon is tradeable when the plain one is. An untradeable
     * form would let a player keep the weapon on a PvP death without a protected slot.
     */
    @Test
    void poisoningAWeaponKeepsItsFlag() {
        List<String> wrong = new ArrayList<>();
        for (PoisonableWeapon weapon : PoisonableWeapon.values()) {
            for (int poisoned : weapon.getPoisonedForms()) {
                if (!flags.get(poisoned).equals(flags.get(weapon.getBase()))) {
                    wrong.add(name(poisoned));
                }
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void aBankNoteIsTradeableWhenItsItemIs() {
        for (boolean tradeable : new boolean[]{true, false}) {
            ItemDefinition item = definition(1, tradeable, OptionalInt.empty());
            ItemDefinition note = definition(2, !tradeable, OptionalInt.of(1)).toNote(item);
            assertEquals(tradeable, note.isTradeable());
        }
    }

    private static ItemDefinition definition(int id, boolean tradeable, OptionalInt unnotedId) {
        return new ItemDefinition(id, "Item", "", 0, 0, 0, 0, 0, 0, 0, false, 0, false, new String[0], new String[0],
                unnotedId, 0, 0, 0, OptionalInt.empty(), 0.0, tradeable);
    }

    /**
     * A shop that names an untradeable item stops the server at boot, which no other test would notice.
     */
    @Test
    void shopsNameOnlyTradeableItems() throws IOException {
        Set<String> tradeable = new HashSet<>();
        flags.forEach((id, flag) -> {
            if (flag) {
                tradeable.add(dump.get(id).get("name").getAsString());
            }
        });
        Pattern line = Pattern.compile("(?m)^\\s*\"([^\"$]+)\" (?:x|zero) \\d[\\d_]*(?: every \\d+)?\\s*(?://.*)?$");
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        List<Path> scripts;
        try (Stream<Path> files = Files.walk(Path.of("src", "main", "kotlin"))) {
            scripts = files.filter(path -> path.toString().endsWith(".kts")).toList();
        }
        for (Path script : scripts) {
            String source = Files.readString(script);
            if (!source.contains("ShopHandler.create")) {
                continue;
            }
            Matcher matcher = line.matcher(source);
            while (matcher.find()) {
                checked++;
                if (!tradeable.contains(matcher.group(1))) {
                    wrong.add(script.getFileName() + ": " + matcher.group(1));
                }
            }
        }
        assertTrue(checked > 100, "shop lines found: " + checked);
        assertEquals(List.of(), wrong);
    }
}
