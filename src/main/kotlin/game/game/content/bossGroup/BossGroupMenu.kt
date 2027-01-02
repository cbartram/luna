package game.content.bossGroup

import api.bot.boss.BossCalls
import api.bot.boss.BossMeetingPlace
import api.bot.boss.BossOutings
import api.bot.boss.BossTarget
import api.bot.boss.PlayerBossGroup
import api.bot.boss.PlayerBossGroup.Status
import api.bot.boss.PlayerBossGroups
import api.bot.zone.SubZone
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder.DialogueOption

/**
 * The dialogues in which a player calls a [PlayerBossGroup] together and leads it.
 *
 * @author cbartram
 */
object BossGroupMenu {

    /**
     * The bank that the menu offers first for each boss, which is the nearest one.
     */
    internal val nearestBank = mapOf(BossTarget.SCURRIUS to SubZone.VARROCK_EAST_BANK,
                                      BossTarget.VETION to SubZone.EDGEVILLE_MAIN,
                                      BossTarget.CALLISTO to SubZone.EDGEVILLE_MAIN,
                                      BossTarget.VENENATIS to SubZone.EDGEVILLE_MAIN)

    /**
     * Opens the menu of the player's group, or the dialogue for a new one.
     */
    fun open(plr: Player) {
        val group = PlayerBossGroups.of(plr)
        when {
            group == null -> chooseBoss(plr)
            group.started -> plr.newDialogue().options(
                "Who is in the group?", { who(it) },
                "Leave, and let them fight on", { leave(it) },
                "Send everybody home", { disband(it) },
                "Never mind", {}).title(titleOf(group)).open()
            else -> plr.newDialogue().options(
                "Set off", { go(it) },
                "Who is in the group?", { who(it) },
                "Send everybody home", { disband(it) },
                "Never mind", {}).title(titleOf(group)).open()
        }
    }

    /**
     * Leads the group to the boss.
     */
    fun go(plr: Player) {
        val group = PlayerBossGroups.of(plr)
        when {
            group == null -> plr.sendMessage(NO_GROUP)
            group.started -> plr.sendMessage("Your group has set off already.")
            !PlayerBossGroups.setOff(plr) -> plr.sendMessage("Nobody has joined your group yet.")
        }
    }

    /**
     * Tells the player what everybody in the group is doing.
     */
    fun who(plr: Player) {
        val group = PlayerBossGroups.of(plr) ?: return plr.sendMessage(NO_GROUP)
        val members = group.members
        if (members.isEmpty()) plr.sendMessage("Nobody has joined your group yet.")
        for (member in members) plr.sendMessage(describe(group, member))
    }

    /**
     * Takes the player out of the group.
     */
    fun leave(plr: Player) {
        val group = PlayerBossGroups.of(plr) ?: return plr.sendMessage(NO_GROUP)
        plr.sendMessage(if (group.started) "You leave the group. The others fight on without you."
            else "You call off the trip to ${group.target.displayName}.")
        PlayerBossGroups.leave(plr)
    }

    /**
     * Sends everybody in the group home.
     */
    fun disband(plr: Player) {
        PlayerBossGroups.of(plr) ?: return plr.sendMessage(NO_GROUP)
        plr.sendMessage("You send everybody in your group home.")
        PlayerBossGroups.disband(plr)
    }

    private fun titleOf(group: PlayerBossGroup) =
        "${group.target.displayName}: ${group.members.size} of ${group.size}"

    private fun describe(group: PlayerBossGroup, member: BossOutings.Member): String {
        val doing = when (group.statusOf(member)) {
            Status.PREPARING -> if (member.shopping) "is getting food and gear" else "is getting ready"
            Status.COMING -> "is on the way to ${group.place.name}"
            Status.WAITING -> "is waiting at ${group.place.name}"
            Status.TRAVELLING -> "is on the way to ${group.target.displayName}"
            Status.FIGHTING -> "is in the lair of ${group.target.displayName}"
            Status.RESTOCKING -> "is getting supplies"
        }
        return "${member.bot.username} (level ${member.bot.combatLevel}) $doing."
    }

    private fun chooseBoss(plr: Player) {
        val wait = PlayerBossGroups.secondsToWait(plr)
        if (wait > 0) return plr.sendMessage("You can call another group in $wait seconds.")
        val targets = PlayerBossGroups.targets
        if (targets.size == 1) return chooseSize(plr, targets.single())
        plr.newDialogue().options(targets.map { target -> DialogueOption(target.displayName) { chooseSize(it, target) } })
            .title("Who do you want to fight?").open()
    }

    private fun chooseSize(plr: Player, target: BossTarget) {
        plr.newDialogue().options(PlayerBossGroups.sizes(target).map { size ->
            DialogueOption(if (size == 1) "1 adventurer" else "$size adventurers") { choosePlace(it, target, size) }
        }).title("Who comes to ${target.displayName}?").open()
    }

    private fun choosePlace(plr: Player, target: BossTarget, size: Int) {
        val bank = nearestBank.getValue(target)
        val places = listOfNotNull(BossMeetingPlace.of(bank), PlayerBossGroups.entrance(target))
        val options = places.map { place -> DialogueOption(capitalized(place)) { create(it, target, size, place) } } +
            DialogueOption("Right here") { createHere(it, target, size) } +
            DialogueOption("Another bank") { chooseBank(it, target, size, bank) }
        plr.newDialogue().options(options).title("Where do you meet?").open()
    }

    private fun chooseBank(plr: Player, target: BossTarget, size: Int, nearest: SubZone) {
        val options = BossMeetingPlace.BANKS.filter { it != nearest }.map(BossMeetingPlace::of)
            .map { place -> DialogueOption(capitalized(place)) { create(it, target, size, place) } }
        plr.newDialogue().options(options).title("Where do you meet?").open()
    }

    private fun createHere(plr: Player, target: BossTarget, size: Int) {
        val place = PlayerBossGroups.here(plr) ?: return plr.sendMessage("Nobody would meet you here.")
        create(plr, target, size, place)
    }

    private fun create(plr: Player, target: BossTarget, size: Int, place: BossMeetingPlace) {
        PlayerBossGroups.create(plr, target, size, place) ?: return plr.sendMessage("You lead a group already.")
        plr.sendMessage("You call for ${if (size == 1) "1 adventurer" else "$size adventurers"} to fight " +
            "${target.displayName}. You meet at ${place.name}.")
        if (PlayerBossGroups.entrance(target) == null) {
            plr.sendMessage("His lair is in the Wilderness. Everybody makes their own way there from its edge.")
        }
        val available = BossCalls.available(target)
        plr.sendMessage(when (available) {
            0 -> "Nobody online is free and strong enough right now, but somebody may still come."
            1 -> "1 adventurer online is strong enough to come."
            else -> "$available adventurers online are strong enough to come."
        })
        plr.sendMessage("Type ::group to set off or to see who is coming.")
    }

    private fun capitalized(place: BossMeetingPlace) = place.name.replaceFirstChar(Char::uppercase)

    private const val NO_GROUP = "You have no group. Type ::group to call one together."
}
