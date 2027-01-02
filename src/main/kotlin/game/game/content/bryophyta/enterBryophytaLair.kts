package game.content.bryophyta

import api.drops.DropTableHandler
import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.bryophyta.BryophytaFight
import game.obj.crossings.ImportedObjects
import io.luna.util.parser.impl.ImportedNpcs

// The gate beside the moss giants of the Varrock Sewers.
object1(ImportedObjects.number(32534)) { BryophytaLair.knock(plr) }
object2(ImportedObjects.number(32534)) { BryophytaLair.sendCount(plr) }

// The rock pile inside, which can also be left without a question.
object1(ImportedObjects.number(32535)) { BryophytaLair.exit(plr) }
object3(ImportedObjects.number(32535)) { BryophytaLair.exit(plr, quick = true) }

object1(ImportedObjects.number(32536)) { BryophytaLair.takeAxe(plr) }

val chest = ImportedObjects.number(56378)
object1(chest) { BryophytaLair.search(plr, gameObject) }
useItem(BryophytaLair.MOSSY_KEY).onObject(chest) { BryophytaLair.search(plr, gameObject) }

val mossGiants = MossyKeyDropTable(usual = 1 of 150, onTask = 1 of 75, inWilderness = 1 of 100)
for (id in listOf(112, 1587, 1588, 1681)) DropTableHandler.addToNpc(id, mossGiants)

// The moss giants of the Iorwerth Dungeon.
DropTableHandler.addToNpc(ImportedNpcs.npc(8736), MossyKeyDropTable(usual = 1 of 120, onTask = 1 of 40))

DropTableHandler.addToNpc(BryophytaFight.BRYOPHYTA, MossyKeyDropTable(usual = 1 of 16, onTask = 1 of 8))
