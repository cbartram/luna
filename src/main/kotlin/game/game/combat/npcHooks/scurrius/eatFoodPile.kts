package game.combat.npcHooks.scurrius

import api.predef.*
import game.obj.entrances.ScurriusLair
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType

// A pile is four objects in a square, and the ones at its back can only be reached over those at its front.
val overThePile = InteractionPolicy(InteractionType.DISTANCE, 2)

for (id in ScurriusLair.foodPiles()) {
    object1(id, { _, _ -> overThePile }) { FoodPileMeal.eat(plr) }
}
