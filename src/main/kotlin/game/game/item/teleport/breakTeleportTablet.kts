package game.item.teleport

import api.predef.*

for (tablet in TeleportTablet.entries) {
    item1(tablet.id) { TeleportTabletBreak.breakTablet(plr, index, tablet) }
}
