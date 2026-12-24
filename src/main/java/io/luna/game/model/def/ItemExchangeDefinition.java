package io.luna.game.model.def;

import java.util.Optional;

/**
 * Defines how an item is traded on the Grand Exchange. Only items with a definition may be traded there, and only while
 * their {@link ItemDefinition} is tradeable. Other code asks {@link #canTrade(int)} or {@link #find(int)}, which both
 * treat a bank note as its item.
 *
 * @param id The unnoted item id.
 * @param limit How many of the item can be bought in 4 hours.
 * @param group The name shared by the items that count against one buy limit, if this item is one of them.
 * @param taxFree If the item is sold without sales tax.
 * @author cbartram
 */
public record ItemExchangeDefinition(int id, int limit, Optional<String> group, boolean taxFree) implements Definition {

    /**
     * Repository of all {@link ItemExchangeDefinition}s keyed by unnoted item id. Being listed here is not enough to
     * trade an item, see {@link #canTrade(int)}.
     */
    public static final DefinitionRepository<ItemExchangeDefinition> ALL = new MapDefinitionRepository<>();

    /**
     * Finds how an item is traded on the Grand Exchange.
     *
     * @param itemId The id of the item or of its bank note.
     * @return The definition of the unnoted item, or empty if it may not be traded.
     */
    public static Optional<ItemExchangeDefinition> find(int itemId) {
        if (!ItemDefinition.isIdValid(itemId)) {
            return Optional.empty();
        }
        return ItemDefinition.ALL.get(itemId)
                .map(item -> item.getUnnotedId().orElse(itemId))
                .flatMap(ItemDefinition.ALL::get)
                .filter(ItemDefinition::isTradeable)
                .flatMap(item -> ALL.get(item.id()));
    }

    /**
     * Determines if an item may be traded on the Grand Exchange.
     *
     * @param itemId The id of the item or of its bank note.
     * @return {@code true} if it may be traded, {@code false} for every other or unknown id.
     */
    public static boolean canTrade(int itemId) {
        return find(itemId).isPresent();
    }
}
