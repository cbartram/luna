package io.luna.util.parser;

import com.google.gson.JsonArray;
import io.luna.util.GsonUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A data file whose entries can also lie in one file for each map area, in the folder beside it that has its name without
 * the ending. The entries of {@code npc_spawns.jsonc} continue in {@code npc_spawns/w1_102_canifis.jsonc}, for example.
 * The files are read in the order of their names, behind the main one.
 *
 * @author cbartram
 */
public final class AreaFiles {

    private AreaFiles() {
    }

    /**
     * The files of the areas that belong to {@code main}, in the order of their names.
     */
    public static List<Path> of(Path main) {
        String name = main.getFileName().toString();
        Path folder = main.resolveSibling(name.substring(0, name.lastIndexOf('.')));
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().matches(".+\\.jsonc?")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the entries of {@code main} followed by those of the areas.
     */
    public static JsonArray read(Path main) {
        List<Path> files = new ArrayList<>();
        files.add(main);
        files.addAll(of(main));
        JsonArray entries = new JsonArray();
        files.forEach(file -> entries.addAll(readOne(file)));
        return entries;
    }

    /**
     * Adds the entries of the areas of {@code main} behind {@code entries}, and returns those.
     */
    public static JsonArray addAreas(JsonArray entries, Path main) {
        of(main).forEach(file -> entries.addAll(readOne(file)));
        return entries;
    }

    private static JsonArray readOne(Path file) {
        try {
            return GsonUtils.readAsType(file, JsonArray.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
