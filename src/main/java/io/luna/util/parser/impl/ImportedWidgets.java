package io.luna.util.parser.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.luna.game.model.def.WidgetDefinition;
import io.luna.util.GsonUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The numbers of the widgets that the packer in {@code data/tools/interfaces} adds to the cache, by their name: that of
 * the interface, followed by a dot and the name of the part.
 * <p>
 * A cache that was built without the packer has none of these widgets, and an older one may lack some, so ask
 * {@link #isInCache(String)} before opening a screen.
 *
 * @author cbartram
 */
public final class ImportedWidgets {

    private static final Path FILE = Path.of("data", "game", "world", "imported_widgets.json");
    private static final Map<String, Integer> NUMBERS = read(FILE);

    private ImportedWidgets() {
    }

    /**
     * Reads a numbers file. A name behind a {@code -} is of a widget that no screen has any more, so it is left out.
     */
    static Map<String, Integer> read(Path file) {
        try {
            Map<String, Integer> numbers = new LinkedHashMap<>();
            JsonObject object = GsonUtils.readAsType(file, JsonObject.class);
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (!entry.getKey().startsWith("-")) {
                    numbers.put(entry.getKey(), entry.getValue().getAsInt());
                }
            }
            return Map.copyOf(numbers);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the numbers of all packed widgets by name.
     */
    public static Map<String, Integer> all() {
        return NUMBERS;
    }

    /**
     * Returns the number of the widget {@code name}.
     */
    public static int id(String name) {
        Integer number = NUMBERS.get(name);
        if (number == null) {
            throw new IllegalArgumentException("No widget is called " + name + ". Describe it in " +
                    "data/tools/interfaces/screens.py and run the packer.");
        }
        return number;
    }

    /**
     * Returns whether the loaded cache has every widget of the screen that {@code name} belongs to.
     */
    public static boolean isInCache(String name) {
        id(name);
        Set<Integer> wanted = screenOf(name, NUMBERS);
        return isComplete(wanted, WidgetDefinition.ALL.lookupAll(definition -> wanted.contains(definition.id()))
                .stream().map(WidgetDefinition::id).collect(Collectors.toSet()));
    }

    /**
     * Returns how many widgets a cache needs to hold the whole screen that {@code name} belongs to. A client whose cache
     * has fewer cannot draw it.
     */
    public static int countFor(String name) {
        id(name);
        return Collections.max(screenOf(name, NUMBERS)) + 1;
    }

    /**
     * The numbers of the screen that {@code name} belongs to: of the interface and of all its parts.
     */
    static Set<Integer> screenOf(String name, Map<String, Integer> numbers) {
        String screen = name.split("\\.", 2)[0];
        return numbers.entrySet().stream()
                .filter(entry -> entry.getKey().equals(screen) || entry.getKey().startsWith(screen + "."))
                .map(Map.Entry::getValue)
                .collect(Collectors.toSet());
    }

    /**
     * Whether a cache with the widgets {@code present} has all of a screen.
     */
    static boolean isComplete(Set<Integer> screen, Set<Integer> present) {
        return !screen.isEmpty() && present.containsAll(screen);
    }
}
