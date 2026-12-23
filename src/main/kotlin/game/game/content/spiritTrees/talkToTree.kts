package game.content.spiritTrees

import api.predef.*
import game.content.spiritTrees.SpiritTree.GNOME_STRONGHOLD
import game.content.spiritTrees.SpiritTree.TREE_GNOME_VILLAGE
import game.content.spiritTrees.SpiritTree.VARROCK

object1(SpiritTrees.STRONGHOLD_TREE) {
    SpiritTrees.talkToOldTree(plr, GNOME_STRONGHOLD.destinations)
}

object1(SpiritTrees.VILLAGE_TREE) {
    SpiritTrees.talkToOldTree(plr, TREE_GNOME_VILLAGE.destinations)
}

for (tree in listOf(SpiritTrees.YOUNG_TREE, VARROCK.objectId)) {
    object1(tree) { SpiritTrees.talkToYoungTree(plr) }
}
