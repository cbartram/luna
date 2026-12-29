package game.obj.entrances

import api.predef.*
import api.predef.ext.*
import game.npc.spawn.Townsfolk
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.mob.block.Animation

/**
 * The icy steps between the skeletal wyverns and their upper area, by their number in the installed cache.
 */
val ICY_STEPS = ImportedObjects.number(8729)

object1(ICY_STEPS) {
    val up = plr.position.y < gameObject.position.y
    val to = Position(gameObject.position.x, gameObject.position.y + if (up) 1 else -1)
    Entrances.sequence(plr, { plr.animation(Animation(if (up) 828 else 827)) }, null, { plr.move(to) })
}

// The entrance to the Royal Titans, whose fight Luna lacks.
val TITANS_TUNNEL = ImportedObjects.number(55986)

object1(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }
object2(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }
object3(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }

// Pieve, who watches the upper skeletal wyverns.
Townsfolk.talk(mapOf(6801 to "Only those sent by a Slayer master may attack the wyverns up here."))
