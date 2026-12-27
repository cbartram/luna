package game.content.blastFurnace

import api.predef.*
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType
import io.luna.game.model.mob.overlay.StandardInterface

/**
 * Offers the coffer's options.
 */
fun openCoffer(player: Player) {
    if (!BlastFurnace.present(player)) return
    player.newDialogue().options("Add coins.", { it.overlays.open(object : NumberInput() {
        override fun input(player: Player, value: Int) {
            BlastFurnace.addCoins(player, value)
        }
    }) }, "Take coins out.", { it.overlays.open(object : NumberInput() {
        override fun input(player: Player, value: Int) {
            BlastFurnace.takeCoins(player, value)
        }
    }) }, "Never mind.", {}).title("Coffer: ${BlastFurnace.coffer(player)} coins (72,000 an hour)").open()
}

on(LoginEvent::class) { BlastFurnace.restore(plr) }
on(ServerLaunchEvent::class) {
    for ((id, position) in listOf(BlastFurnace.BANK_CHEST_OBJECT to BlastFurnace.BANK_CHEST,
        BlastFurnace.COFFER_OBJECT to BlastFurnace.COFFER)) {
        world.objects.register(GameObject.createDynamic(ctx, id, position, ObjectType.DEFAULT, ObjectDirection.EAST,
            ChunkUpdatableView.globalView()))
    }
}
object1(BlastFurnace.COFFER_OBJECT) { if (gameObject.position == BlastFurnace.COFFER) openCoffer(plr) }
for (id in listOf(3294, 3295)) npc1(id) {
    if (BlastFurnace.present(plr)) {
        plr.newDialogue().npc(targetNpc.id, "Put coins in the coffer by the bank chest and",
            "we'll run the furnace for you. It costs 72,000 an hour.").open()
    }
}

npc1(2553) {
    if (!BlastFurnace.present(plr)) return@npc1
    val foreman = targetNpc
    plr.newDialogue().options("Pay ${BlastFurnace.FEE} coins for ten minutes.", { BlastFurnace.pay(it, foreman) },
        "Show me the furnace plan.", { it.overlays.open(StandardInterface(14578)) },
        "No, thank you.", {}).title("Blast Furnace access (free at 60 Smithing)").open()
}
object1(9100) { BlastFurnace.deposit(plr) }
object1(9088) { BlastFurnace.collectCoke(plr) }
for (id in 9085..9087) object1(id) { BlastFurnace.refuel(plr) }
object1(9090) { BlastFurnace.operate(plr, BlastFurnaceWorkAction.Role.PUMP) }
object1(9097) { BlastFurnace.operate(plr, BlastFurnaceWorkAction.Role.PEDALS) }
object1(9089) {
    if (BlastFurnace.present(plr)) {
        BlastFurnace.publish(plr)
        plr.overlays.open(BlastFurnaceGauge())
    }
}
object1(9143) { BlastFurnace.fillBucket(plr, gameObject) }
object1(BlastFurnaceAnvilGate.CLOSED) { BlastFurnaceAnvilGate.open(plr, gameObject) }
for (id in listOf(9092, 9093, 9095, 9096)) object1(id) { BlastFurnace.openStock(plr) }
for (damage in BlastFurnace.Damage.entries) object1(damage.broken) { BlastFurnace.repair(plr, damage) }
useItem(1929).onObject(9092) { BlastFurnace.cool(plr) }
useItem(1929).onObject(9095) { BlastFurnace.cool(plr) }
for (bar in BlastFurnaceInterface.order) {
    button(BlastFurnaceInterface.ID + 1 + BlastFurnaceInterface.single.getValue(bar)) {
        plr.overlays.getOverlay(BlastFurnaceInterface::class.java)?.take(plr, bar, false)
    }
    button(BlastFurnaceInterface.allButton(bar)) {
        plr.overlays.getOverlay(BlastFurnaceInterface::class.java)?.take(plr, bar, true)
    }
}
