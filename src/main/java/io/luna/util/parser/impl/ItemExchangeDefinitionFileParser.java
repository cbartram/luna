package io.luna.util.parser.impl;

import com.google.common.collect.ImmutableList;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.luna.game.model.def.ItemDefinition;
import io.luna.game.model.def.ItemExchangeDefinition;
import io.luna.util.parser.JsonFileParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Optional;

import static com.google.common.base.Preconditions.checkArgument;
import static org.apache.logging.log4j.util.Unbox.box;

/**
 * Loads the items that may be traded on the Grand Exchange, after the item definitions. Any bad entry stops the server
 * from starting.
 *
 * @author cbartram
 */
public final class ItemExchangeDefinitionFileParser extends JsonFileParser<JsonObject> {

    /**
     * The logger.
     */
    private static final Logger logger = LogManager.getLogger();

    /**
     * Creates the parser for the shipped list.
     */
    public ItemExchangeDefinitionFileParser() {
        this(Paths.get("data", "game", "def", "items", "exchange.jsonc"));
    }

    /**
     * Creates a parser for a list in another file.
     *
     * @param path The file.
     */
    ItemExchangeDefinitionFileParser(Path path) {
        super(path);
    }

    @Override
    public JsonArray newParser(BufferedReader reader) {
        // Checked before the entries are read one by one, because an exception thrown there only skips the entry.
        var entries = super.newParser(reader);
        for (var entry : entries) {
            checkArgument(entry.isJsonObject(), "Exchange entry is not an object: %s", entry);
        }
        return entries;
    }

    @Override
    public JsonObject convert(JsonObject token) {
        // Entries are read in onCompleted, because an exception thrown here only skips the entry.
        return token;
    }

    @Override
    public void onCompleted(ImmutableList<JsonObject> tokenObjects) {
        var ids = new HashSet<Integer>();
        var definitions = ImmutableList.<ItemExchangeDefinition>builder();
        for (JsonObject token : tokenObjects) {
            var definition = read(token);
            checkArgument(ids.add(definition.id()), "Duplicate exchange item ID: %s", definition.id());
            definitions.add(definition);
        }
        ItemExchangeDefinition.ALL.storeAndLock(definitions.build());
        logger.debug("Loaded {} item exchange definitions!", box(ids.size()));
    }

    /**
     * Reads one entry of the list.
     *
     * @param token The entry.
     * @return The definition.
     * @throws IllegalArgumentException If the item is unknown or a bank note, or has no buy limit of at least 1.
     */
    private static ItemExchangeDefinition read(JsonObject token) {
        checkArgument(token.has("id"), "Exchange entry without an item ID: %s", token);
        int id = token.get("id").getAsBigDecimal().intValueExact();
        checkArgument(ItemDefinition.isIdValid(id) && ItemDefinition.ALL.get(id).isPresent(),
                "Unknown exchange item ID: %s", id);
        checkArgument(!ItemDefinition.ALL.retrieve(id).isNoted(), "Exchange items must not be bank notes: %s", id);
        checkArgument(token.has("limit"), "Exchange item without a buy limit: %s", id);
        int limit = token.get("limit").getAsBigDecimal().intValueExact();
        checkArgument(limit >= 1, "Exchange buy limit must be at least 1: %s", id);
        Optional<String> group = Optional.ofNullable(token.get("group")).map(name -> name.getAsString());
        boolean taxFree = token.has("tax_free") && token.get("tax_free").getAsBoolean();
        return new ItemExchangeDefinition(id, limit, group, taxFree);
    }
}
