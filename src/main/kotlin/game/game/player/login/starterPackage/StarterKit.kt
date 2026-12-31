package game.player.login.starterPackage

import engine.coins.CoinLedger
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import game.player.login.firstLogin
import game.player.login.firstLoginHelpDue
import io.luna.game.model.EntityState
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.PlayerAppearance.DesignPlayerInterface

/**
 * What an account receives on its first login. A person gets the items that Old School hands out on Tutorial Island and
 * a Dramen staff, followed by a few lines about where to start. A bot gets the kit that its scripts work with.
 *
 * @author cbartram
 */
object StarterKit {

    /**
     * The lines that tell a new player where they are and what to do first.
     */
    val HELP = listOf(
        "You are in Lumbridge. Your 25 coins are in the castle bank, upstairs.",
        "To start, cut trees nearby or fight goblins east of the river.",
        "Type ::commands to see your commands. ::home brings you back here.")

    /**
     * The inventory of a new player.
     */
    fun playerItems(): List<Item> = listOf(
        Item(1351), // Bronze axe
        Item(1265), // Bronze pickaxe
        Item(590), // Tinderbox
        Item(303), // Small fishing net
        Item(315), // Shrimps
        Item(1205), // Bronze dagger
        Item(1277), // Bronze sword
        Item(1171), // Wooden shield
        Item(841), // Shortbow
        Item(882, 25), // Bronze arrow
        Item(556, 25), // Air rune
        Item(558, 15), // Mind rune
        Item(555, 6), // Water rune
        Item(557, 4), // Earth rune
        Item(559, 2), // Body rune
        Item(1925), // Bucket
        Item(1931), // Pot
        Item(2309), // Bread
        Item(772)) // Dramen staff

    /**
     * The bank of a new player.
     */
    fun playerBankItems(): List<Item> = listOf(Item(995, 25)) // Coins

    /**
     * The inventory of a new bot.
     */
    fun botItems(): List<Item> = listOf(
        item("Coins", 10_000),
        item("Iron scimitar"),
        item("Shortbow"),
        item("Bronze arrow", 100),
        item("Staff"))

    /**
     * Gives [plr] its kit and opens the character screen. The items and the end of the first login are part of the same
     * save, so the kit is given once, also to a player who closes the client on the character screen.
     */
    fun firstLogin(plr: Player) {
        if (plr.isRealBot()) {
            val items = botItems()
            plr.inventory.addAll(items)
            CoinLedger.live.started(plr, items)
        } else {
            val items = playerItems()
            val banked = playerBankItems()
            plr.inventory.addAll(items)
            plr.bank.addAll(banked)
            CoinLedger.live.started(plr, items + banked)
            plr.firstLoginHelpDue = true
        }
        plr.overlays.open(DesignPlayerInterface())
        plr.firstLogin = false
        if (plr.firstLoginHelpDue) {
            showHelp(plr)
        }
    }

    /**
     * Sends [HELP] once the character screen is closed. A player who logs out before that gets it at the next login.
     */
    fun showHelp(plr: Player) {
        plr.world.schedule(1) {
            if (plr.state != EntityState.ACTIVE) {
                it.cancel()
            } else if (!plr.overlays.has(DesignPlayerInterface::class.java)) {
                HELP.forEach { line -> plr.sendMessage(line) }
                plr.firstLoginHelpDue = false
                it.cancel()
            }
        }
    }
}
