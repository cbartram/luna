package game.content.silentNpcs

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.EventPriority
import io.luna.game.event.impl.NpcClickEvent.NpcFirstClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcSecondClickEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.interact.InteractionPolicy

// Both run before the treasure trail listener, so they see the clue or supplies that it is about to change.
// The player only walks up to an NPC here when nothing else answers, so that other listeners keep their own reach.
fun reach(option: Int) = InteractionPolicySupplier { player, target ->
    if (target is Npc && SilentNpcs.isSilent(player, target, option))
        InteractionPolicy.STANDARD_SIZE else InteractionPolicy.UNSPECIFIED
}

on(NpcFirstClickEvent::class, EventPriority.NORMAL, reach(0)) {
    if (SilentNpcs.isSilent(plr, targetNpc, 0)) SilentNpcs.talk(plr, targetNpc, 0)
}

on(NpcSecondClickEvent::class, EventPriority.NORMAL, reach(2)) {
    if (SilentNpcs.isSilent(plr, targetNpc, 2)) SilentNpcs.talk(plr, targetNpc, 2)
}

// The to do list of real dialogues. It waits a tick, so that the dialogues that other scripts add at launch count.
on(ServerLaunchEvent::class) {
    world.scheduleOnce(1) {
        if (logger.isDebugEnabled) {
            val silent = SilentNpcs.silentSpawns(world.npcs)
            logger.debug("{} NPC types on the map have a talk option without a dialogue: {}", silent.size,
                         silent.joinToString("; ") { (npc, spawns) -> "${npc.name} (${npc.id()}) x$spawns" })
        }
    }
}
