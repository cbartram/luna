package api.widget

import io.luna.game.model.mob.Player
import io.luna.net.msg.out.WidgetVisibilityMessageWriter
import io.luna.util.parser.impl.ImportedWidgets

/**
 * A button with several options, which an `Options` part of `data/tools/interfaces/layout.py` put on a packed screen. It
 * is one button for each option on the same spot, each in a layer of its own. Options count from 1, in the order of the
 * part, and the first one that is shown is the left click. Register what an option does with `button(it.id(1)) { }`.
 *
 * An option that is taken away is not in the client's menu, and `ClientPacketValidator` drops a click on it. The client
 * forgets this when the window closes and the server does not, so a screen shows its options each time it opens.
 *
 * @author cbartram
 */
class OptionButton(private val buttons: List<Int>, private val layers: List<Int>) {

    /**
     * The button that is called [name] in `imported_widgets.json`, such as `exchange_parts.slot`.
     */
    constructor(name: String) : this(idsOf(name, ""), idsOf(name, ".layer"))

    init {
        require(buttons.isNotEmpty() && buttons.size == layers.size) { "every option needs a button and a layer" }
    }

    /**
     * The number of options.
     */
    val size: Int get() = buttons.size

    /**
     * The widget that the server hears when [option] is clicked.
     */
    fun id(option: Int): Int = buttons[option - 1]

    /**
     * Offers only [options], and takes all others away. Without any, the button cannot be clicked at all.
     */
    fun showOnly(player: Player, vararg options: Int) {
        require(options.all { it in 1..size }) { "the options are 1 to $size" }
        layers.forEachIndexed { index, layer ->
            player.queue(WidgetVisibilityMessageWriter(layer, index + 1 !in options))
        }
    }

    /**
     * Offers every option.
     */
    fun showAll(player: Player) = showOnly(player, *IntArray(size) { it + 1 })

    private companion object {

        /**
         * The numbers of `name.1`, `name.2` and so on, each followed by [suffix].
         */
        fun idsOf(name: String, suffix: String): List<Int> =
            generateSequence(1) { it + 1 }
                .map { ImportedWidgets.all()["$name.$it$suffix"] }
                .takeWhile { it != null }
                .map { it!! }
                .toList()
                .also { require(it.isNotEmpty()) { "no widget is called $name.1$suffix" } }
    }
}
