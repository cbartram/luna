package io.luna.util.parser.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.luna.util.GsonUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;

/**
 * The numbers that NPCs and graphics of the newer cache, and the animations the server plays for them, have in the 377
 * cache.
 * <p>
 * The importer in {@code data/tools/maps} adds the NPCs of its {@code npcs.txt} after the last 377 one and writes their
 * numbers by the Old School ones. Data files name such an NPC with {@code old_school_id}, and then its animations by
 * their Old School numbers too, so that neither depends on the order of an import.
 *
 * @author cbartram
 */
public final class ImportedNpcs {

    private static final Path FOLDER = Paths.get("data", "game", "world");
    private static final Map<Integer, Integer> NPCS = read("imported_npcs.json");
    private static final Map<Integer, Integer> ANIMATIONS = read("imported_animations.json");
    private static final Map<Integer, Integer> GRAPHICS = read("imported_graphics.json");
    private static final Map<Integer, Integer> GRAVES = read("imported_grave.json");

    private ImportedNpcs() {
    }

    private static Map<Integer, Integer> read(String file) {
        try {
            Map<Integer, Integer> numbers = new HashMap<>();
            JsonObject object = GsonUtils.readAsType(FOLDER.resolve(file), JsonObject.class);
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                numbers.put(Integer.parseInt(entry.getKey()), entry.getValue().getAsInt());
            }
            return Map.copyOf(numbers);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the numbers in the cache of all imported NPCs, by their Old School number.
     */
    public static Map<Integer, Integer> all() {
        return NPCS;
    }

    /**
     * Returns the number in the cache of the Old School NPC {@code id}.
     */
    public static int npc(int id) {
        return find(NPCS, id, "NPC");
    }

    /**
     * Returns the number in the cache of the Old School animation {@code id}, or -1 for -1.
     */
    public static int animation(int id) {
        return id == -1 ? -1 : find(ANIMATIONS, id, "Animation");
    }

    /**
     * Returns the number in the cache of the Old School graphic {@code id}, which {@code graphics.txt} lists.
     */
    public static int graphic(int id) {
        return find(GRAPHICS, id, "Graphic");
    }

    /**
     * Returns the number in the cache of the object that looks like the Old School grave NPC {@code id}, or nothing if
     * the importer left it out.
     */
    public static OptionalInt grave(int id) {
        Integer number = GRAVES.get(id);
        return number == null ? OptionalInt.empty() : OptionalInt.of(number);
    }

    /**
     * Returns the number in the cache of the NPC that a data file names with {@code id} or {@code old_school_id}.
     */
    public static int idOf(JsonObject token) {
        return token.has("old_school_id") ? npc(token.get("old_school_id").getAsInt()) : token.get("id").getAsInt();
    }

    private static int find(Map<Integer, Integer> numbers, int id, String kind) {
        Integer number = numbers.get(id);
        if (number == null) {
            throw new IllegalArgumentException(kind + " " + id + " was not imported. Add it to the lists in " +
                    "data/tools/maps and run the importer.");
        }
        return number;
    }
}
