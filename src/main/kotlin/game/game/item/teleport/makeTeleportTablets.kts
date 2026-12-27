package game.item.teleport

import api.predef.*

for (bookcase in TeleportTabletLectern.BOOKCASES) {
    useItem(MakeTeleportTabletAction.SOFT_CLAY).onObject(bookcase) { TeleportTabletLectern.open(plr) }
}
