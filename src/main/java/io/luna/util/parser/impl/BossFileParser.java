package io.luna.util.parser.impl;

import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import io.luna.game.model.mob.combat.state.NpcCombatContext;
import io.luna.util.GsonUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Parses the npc boss id definition file and loads the resulting ids into {@link NpcCombatContext}.
 *
 * @author lare96
 */
public final class BossFileParser implements Runnable {

    /**
     * The logger.
     */
    private static final Logger logger = LogManager.getLogger();

    @Override
    public void run() {
        try {
            Path file = Paths.get("data", "game", "def", "npcs", "bosses.jsonc");
            // An imported boss is an object with its Old School number, all others are plain numbers.
            ImmutableSet.Builder<Integer> bosses = ImmutableSet.builder();
            for (JsonElement boss : GsonUtils.readAsType(file, JsonArray.class)) {
                bosses.add(boss.isJsonObject() ? ImportedNpcs.idOf(boss.getAsJsonObject()) : boss.getAsInt());
            }
            NpcCombatContext.setBosses(bosses.build());
        } catch (IOException e) {
            logger.catching(e);
        }
    }
}