package io.luna.game.model.item.economy;

/**
 * One trade of the Grand Exchange between a buy offer and a sell offer, as far as the guide prices need it.
 *
 * @param itemId The item that was traded.
 * @param quantity How many were traded.
 * @param price What the buyer paid for each item, which is the price before tax.
 * @param buyer The account of the buy offer.
 * @param seller The account of the sell offer.
 * @param buyOffer The id of the buy offer.
 * @param sellOffer The id of the sell offer.
 * @param buyOpen If the buy offer can trade again.
 * @param sellOpen If the sell offer can trade again.
 * @param time When the trade was made, in milliseconds.
 * @author cbartram
 */
public record ExchangeFill(int itemId, int quantity, int price, String buyer, String seller, long buyOffer,
                           long sellOffer, boolean buyOpen, boolean sellOpen, long time) {
}
