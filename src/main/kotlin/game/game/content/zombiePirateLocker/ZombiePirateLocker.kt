package game.content.zombiePirateLocker

import api.drops.DropTableHandler
import api.predef.*
import api.predef.ext.*
import game.player.Animations
import game.player.Sound
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject

/**
 * The loot of a Zombie Pirate's Locker, from the Old School RuneScape wiki: the drops of the zombie pirates in twice
 * the amount, and the Teleport anchoring scroll as a roll of its own.
 *
 * @author cbartram
 */
object ZombiePirateLocker {

    /**
     * The key, which is used up.
     */
    const val KEY = 8051

    /**
     * The locker in Old School.
     */
    const val LOCKER = 53222

    /**
     * The table that every key rolls once.
     */
    val LOOT = DropTableHandler.createSimple {
        565 x 60..120 chance (4 of 173) // Blood rune
        560 x 60..180 chance (4 of 173) // Death rune
        562 x 60..180 chance (4 of 173) // Chaos rune
        558 x 60..180 chance (4 of 173) // Mind rune
        1391 x 2..6 chance (8 of 173) // Battlestaff
        1123 x 2 chance (6 of 173) // Adamant platebody
        1147 x 2 chance (6 of 173) // Rune med helm
        1347 x 2 chance (6 of 173) // Rune warhammer
        1373 x 2 chance (6 of 173) // Rune battleaxe
        1303 x 2 chance (6 of 173) // Rune longsword
        1289 x 2 chance (6 of 173) // Rune sword
        1432 x 2 chance (6 of 173) // Rune mace
        1215 x 2 chance (1 of 173) // Dragon dagger
        1305 x 2 chance (1 of 173) // Dragon longsword
        4587 x 2 chance (1 of 173) // Dragon scimitar
        8050 x 20..60 chance (12 of 173) // Blighted ancient ice sack
        995 x 2_000..16_000 chance (12 of 173) // Coins
        2 x 40..200 chance (12 of 173) // Cannonball
        8052 x 10..20 chance (8 of 173) // Adamant seeds
        8041 x 10..30 chance (12 of 173) // Blighted anglerfish, noted
        8037 x 10..30 chance (12 of 173) // Blighted manta ray, noted
        8039 x 10..30 chance (12 of 173) // Blighted karambwan, noted
        8043 x 2..6 chance (12 of 173) // Blighted super restore(4), noted
        445 x 10..30 chance (12 of 173) // Gold ore, noted
    }

    /**
     * The roll for the scroll.
     */
    val SCROLL = DropTableHandler.createSimple {
        8053 x 1 chance (1 of 275) // Teleport anchoring scroll
    }

    /**
     * Opens [locker] with one key of [plr].
     */
    fun open(plr: Player, locker: GameObject) {
        plr.interact(locker)
        if (!plr.inventory.remove(Item(KEY))) {
            plr.playSound(Sound.LOCKED)
            plr.sendMessage("The locker is locked. You need the key of a zombie pirate.")
            return
        }
        plr.animation(Animations.PICKPOCKET)
        plr.playSound(Sound.CHEST_OPEN)
        plr.sendMessage("You unlock the locker with your key.")
        (LOOT.roll(plr, locker) + SCROLL.roll(plr, locker)).forEach(plr::giveItem)
    }
}
