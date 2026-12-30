package game.skill.cooking.cookFood

import api.predef.*
import api.predef.ext.*
import game.skill.cooking.cookFood.Cooking.COOKING_OBJECTS
import game.skill.cooking.cookFood.Cooking.FIRES
import game.skill.cooking.cookFood.MakeWineActionItem.Companion.wineFermentTask
import game.content.randomEvents.RandomEvents
import game.player.Animations
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.event.impl.LoginEvent
import io.luna.game.model.item.Item
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.`object`.GameObject

/**
 * Opens the [CookingInterface] if the recipe accepts the cooking source.
 */
fun open(plr: Player, obj: GameObject, food: Food) {
    if (!food.cooksOn(obj.id)) {
        plr.sendMessage(if (food == Food.BAKED_POTATO) "This has to be cooked on a range." else food.source.refusal)
        return
    }
    if (food.raw in MakeSinewAction.MEATS && obj.id !in FIRES && !plr.isBot) {
        openMeatMenu(plr, obj, food)
        return
    }
    plr.overlays.open(CookingInterface(food, obj.id in FIRES, obj))
}

/**
 * Asks whether to cook meat on a range or to dry it into sinew.
 */
fun openMeatMenu(plr: Player, range: GameObject, food: Food) {
    plr.overlays.open(object : MakeItemDialogue(food.cooked, MakeSinewAction.SINEW) {
        override fun make(plr: Player, id: Int, index: Int, forAmount: Int) {
            if (id == MakeSinewAction.SINEW) {
                plr.submitAction(MakeSinewAction(plr, food.raw, range, forAmount))
            } else {
                startCooking(plr, range, food, false, forAmount)
            }
        }
    })
}

/**
 * Starts the [CookFoodActionItem] if [cookObj] is still within reach.
 */
fun startCooking(plr: Player, cookObj: GameObject, food: Food, usingFire: Boolean, amount: Int) {
    if (cookObj.state != EntityState.ACTIVE ||
        !world.collisionManager.reached(plr, cookObj, InteractionPolicy.STANDARD_SIZE)) {
        plr.sendMessage("I can't reach that!")
        return
    }
    plr.submitAction(CookFoodActionItem(plr, cookObj, food, usingFire, amount))
}

/**
 * Starts the [CookFoodActionItem] if the selected cooking source is still within reach.
 */
fun cook(plr: Player, amount: Int? = null) {
    val inter = plr.overlays[CookingInterface::class] ?: return
    // Close the menu now, so another click in the same tick finds it shut and starts nothing.
    plr.overlays.closeWindows(false)

    val food = inter.food
    startCooking(plr, inter.cookObj, food, inter.usingFire, amount ?: plr.inventory.computeAmountForId(food.raw))
}

/**
 * Check for unfermented wines on login.
 */
on(LoginEvent::class) {
    plr.wineFermentTask = FermentWineTask(plr)
    world.schedule(plr.wineFermentTask)
}

/**
 * Use raw food on fire and stove.
 */
Food.RAW_TO_FOOD.forEach { (rawId, food) ->
    COOKING_OBJECTS.forEach { sourceId ->
        useItem(rawId).onObject(sourceId) { open(plr, gameObject, food) }
    }
}

// Lost City revision-377 cooking_burn_meat recipe. Recooking already-cooked meat grants no XP.
COOKING_OBJECTS.forEach { sourceId ->
    useItem(Cooking.COOKED_MEAT).onObject(sourceId) {
        val cookObj = gameObject
        val usingFire = cookObj.id in FIRES
        plr.submitAction(object : InventoryAction(plr, true, 4, 1) {
            override fun executeIf(start: Boolean): Boolean =
                cookObj.state == EntityState.ACTIVE &&
                    world.collisionManager.reached(mob, cookObj, InteractionPolicy.STANDARD_SIZE) &&
                    (!start || !RandomEvents.offerProduction(mob, remove()))

            override fun remove() = listOf(Item(Cooking.COOKED_MEAT))

            override fun add() = listOf(Item(Cooking.BURNT_MEAT))

            override fun execute() {
                mob.face(cookObj.position)
                mob.animation(if (usingFire) Animations.FIRE_COOKING else Animations.RANGE_COOKING)
                mob.sendMessage("You deliberately burn the cooked meat.")
                mob.playSound(Sound.FRY)
            }
        })
    }
}

/**
 * Button clicks from the [CookingInterface].
 */
button(13720) { cook(plr, 1) }
button(13719) { cook(plr, 5) }
button(13717) { cook(plr) }
button(13718) {
    if (CookingInterface::class !in plr.overlays) return@button
    plr.overlays.open(object : NumberInput() {
        override fun input(player: Player, value: Int) = cook(plr, value)
    })
}
