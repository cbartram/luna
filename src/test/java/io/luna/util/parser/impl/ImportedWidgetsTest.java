package io.luna.util.parser.impl;

import api.bot.webwalk.TestCache;
import com.google.common.collect.ImmutableList;
import io.luna.game.cache.Cache;
import io.luna.game.cache.codec.WidgetDefinitionDecoder;
import io.luna.game.model.def.WidgetDefinition;
import io.luna.game.model.def.WidgetDefinition.WidgetType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks the widget numbers that the packer wrote against its free range and against the installed cache.
 *
 * @author cbartram
 */
final class ImportedWidgetsTest {

    @Test
    void numbersAreUniqueAndInTheFreeRange() {
        Map<String, Integer> numbers = ImportedWidgets.all();
        assertEquals(numbers.size(), new HashSet<>(numbers.values()).size());
        for (int id : numbers.values()) {
            assertTrue(id >= 18_786 && id < 20_000, "widget " + id);
        }
    }

    @Test
    void aScreenNeedsEveryOneOfItsWidgets() {
        Map<String, Integer> numbers = Map.of("shop", 1, "shop.title", 2, "shop.list.over", 3, "shopping", 4);
        Set<Integer> screen = ImportedWidgets.screenOf("shop.title", numbers);

        assertEquals(Set.of(1, 2, 3), screen);
        assertTrue(ImportedWidgets.isComplete(screen, Set.of(1, 2, 3, 9)));
        assertFalse(ImportedWidgets.isComplete(screen, Set.of(1, 2)));
        assertFalse(ImportedWidgets.isComplete(Set.of(), Set.of(1)));
    }

    @Test
    void removedWidgetsAreLeftOut(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("numbers.json"), "{\"a\": 18786, \"-a.gone\": 18787}");

        assertEquals(Map.of("a", 18_786), ImportedWidgets.read(file));
    }

    /**
     * The 377 cache uses none of the numbers, and a cache packed with {@code --test} has the whole test screen.
     */
    @Test
    void testScreenIsInTheCacheInFullOrNotAtAll() throws Exception {
        Map<Integer, WidgetDefinition> widgets = installedWidgets();
        Set<Integer> screen = ImportedWidgets.screenOf("exchange_test", ImportedWidgets.all());

        long present = screen.stream().filter(widgets::containsKey).count();

        assertTrue(present == 0 || present == screen.size(), present + " of " + screen.size() + " widgets");
    }

    @Test
    void packedPartsScreenHasEveryWidget() throws Exception {
        Map<Integer, WidgetDefinition> widgets = installedWidgets();
        Set<Integer> screen = ImportedWidgets.screenOf("exchange_parts", ImportedWidgets.all());

        long present = screen.stream().filter(widgets::containsKey).count();
        assumeTrue(present > 0, "the cache has no test screen");

        assertEquals(screen.size(), present);
    }

    /**
     * Each option is a button in a layer of its own, and the first option is the last of them, which a left click takes.
     */
    @Test
    void packedOptionsAreStackedWithTheFirstOnTop() throws Exception {
        Map<Integer, WidgetDefinition> widgets = installedWidgets();
        assumeTrue(widgets.containsKey(ImportedWidgets.id("exchange_parts")), "the cache has no test screen");

        List<Integer> children = widgets.get(ImportedWidgets.id("exchange_parts.window")).getChildren();
        List<Integer> layers = new ArrayList<>();
        for (int option = 1; option <= 3; option++) {
            WidgetDefinition layer = widgets.get(ImportedWidgets.id("exchange_parts.slot." + option + ".layer"));
            int button = ImportedWidgets.id("exchange_parts.slot." + option);
            assertEquals(List.of(button), layer.getChildren());
            assertEquals(1, widgets.get(button).getActionType());
            layers.add(children.indexOf(layer.id()));
        }
        assertTrue(layers.get(0) > layers.get(1) && layers.get(1) > layers.get(2), layers.toString());
        assertEquals(3, widgets.get(ImportedWidgets.id("exchange_parts.close")).getActionType());
    }

    @Test
    void packedTestScreenIsAsDescribed() throws Exception {
        Map<Integer, WidgetDefinition> widgets = installedWidgets();
        assumeTrue(widgets.containsKey(ImportedWidgets.id("exchange_test")), "the cache has no test screen");

        WidgetDefinition root = widgets.get(ImportedWidgets.id("exchange_test"));
        assertEquals(WidgetType.CONTAINER, root.getType());
        assertTrue(root.getChildren().contains(ImportedWidgets.id("exchange_test.confirm")));
        assertEquals(1, widgets.get(ImportedWidgets.id("exchange_test.confirm")).getActionType());
        assertEquals(WidgetType.TEXT, widgets.get(ImportedWidgets.id("exchange_test.text")).getType());
        assertEquals(WidgetType.ITEM_GRID, widgets.get(ImportedWidgets.id("exchange_test.item")).getType());
    }

    private static Map<Integer, WidgetDefinition> installedWidgets() throws Exception {
        TestCache.INSTANCE.require377();
        Cache cache = new Cache();
        cache.open();
        // The shared repository of definitions may already be locked by another test.
        ImmutableList.Builder<WidgetDefinition> decoded = ImmutableList.builder();
        new WidgetDefinitionDecoder().decode(cache, decoded);
        cache.close();
        return decoded.build().stream().collect(Collectors.toMap(WidgetDefinition::id, Function.identity()));
    }
}
