package engine.coins

/**
 * Where coins come from and where they go. A source has a name of its own only where the dashboard tells it apart,
 * so that everything else needs no code: it is [OTHER] without saying so.
 *
 * @property key The name in the history on the disk and in the answers of the dashboard.
 * @author cbartram
 */
enum class CoinSource(val key: String) {
    ALCHEMY("alchemy"),
    DROPS("drops"),
    SHOP_SALES("shop_sales"),
    SHOP_PURCHASES("shop_purchases"),
    THIEVING("thieving"),
    STARTER("starter"),
    TAX("tax"),
    FEES("fees"),
    GROUND("ground"),
    OTHER("other")
}
