package game.combat.npcHooks.scurrius

import api.predef.*
import game.obj.entrances.ScurriusLair

for (id in ScurriusLair.foodPiles()) {
    object1(id, { _, _ -> FoodPileMeal.REACH }) { FoodPileMeal.eat(plr) }
}
