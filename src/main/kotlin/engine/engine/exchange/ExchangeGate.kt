package engine.exchange

/**
 * What [GrandExchange] asks before it changes something that has to be kept on the disk.
 *
 * @author cbartram
 */
internal interface ExchangeGate {

    /** If changes can be kept now. While they cannot, nothing is placed, traded, aborted or collected. */
    val isAvailable: Boolean

    /** If every change of an offer is on the disk. */
    fun isSaved(offerId: Long): Boolean

    companion object {

        /** The gate of an exchange that keeps nothing. */
        val OPEN = object : ExchangeGate {
            override val isAvailable = true
            override fun isSaved(offerId: Long) = true
        }
    }
}
