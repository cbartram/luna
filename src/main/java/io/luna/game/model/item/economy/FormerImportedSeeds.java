package io.luna.game.model.item.economy;

/**
 * The prices that the items of the newer cache had before they got a seed: their value, or the economy minimum.
 * {@link WorldEconomy} gives the seed to saved prices that still carry one of these and were never traded.
 *
 * @author cbartram
 */
final class FormerImportedSeeds {

    /**
     * Pairs of an item id and the guide price it has without a seed.
     */
    static final int[][] PRICES = {
            // Black mask, dragon pickaxe and amylase crystal.
            {7960, 3000}, {7963, 97950}, {7972, 20},
            // Teleport tablets.
            {7979, 5}, {7980, 5}, {7981, 5}, {7982, 5}, {7983, 5}, {7984, 5},
            // Stamina and super combat potions, from four doses to one.
            {7985, 400}, {7987, 300}, {7989, 200}, {7991, 100}, {7993, 250}, {7995, 170}, {7997, 90}, {7999, 40}
    };

    private FormerImportedSeeds() {
    }
}
