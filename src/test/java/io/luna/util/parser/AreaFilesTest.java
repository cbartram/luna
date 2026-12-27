package io.luna.util.parser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks which files {@link AreaFiles} reads, and in what order.
 *
 * @author cbartram
 */
final class AreaFilesTest {

    @TempDir
    Path folder;

    @Test
    void readsTheMainFileAndThenTheAreasByName() throws IOException {
        Path main = Files.writeString(folder.resolve("spawns.jsonc"), "[1]");
        Path areas = Files.createDirectory(folder.resolve("spawns"));
        Files.writeString(areas.resolve("w2_101_b.jsonc"), "[ // A remark\n3]");
        Files.writeString(areas.resolve("w1_102_a.json"), "[2]");
        Files.writeString(areas.resolve("notes.txt"), "no data");

        assertEquals("[1,2,3]", AreaFiles.read(main).toString());
    }

    @Test
    void aFileWithoutAFolderHasNoAreas() throws IOException {
        Path main = Files.writeString(folder.resolve("spawns.jsonc"), "[1]");

        assertEquals(List.of(), AreaFiles.of(main));
        assertEquals("[1]", AreaFiles.read(main).toString());
    }
}
