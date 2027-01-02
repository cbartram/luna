package game.player.command

import api.bot.isRealBot
import api.collectionlog.CollectionLog
import api.event.Matcher
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import com.google.common.collect.HashMultimap
import game.player.QuestJournalInterface
import game.player.PasswordChange
import game.content.treasureTrails.TrailCounts
import game.content.treasureTrails.TrailTier
import io.luna.game.event.impl.CommandEvent
import io.luna.game.model.mob.PlayerRights

/**
 * A command that changes the password of a player.
 */
cmd("changepass") {
    PasswordChange.start(plr)
}

/**
 * A command that ends every login the player saved with "Stay logged in", on all of their computers.
 */
cmd("forgetlogins") {
    val player = plr
    world.loginService.forgetSavedLogins(player.username).whenCompleteAsync({ count, error ->
        when {
            error != null -> player.sendMessage("Your saved logins could not be removed. Please try again.")
            count == 0 -> player.sendMessage("You have no saved logins.")
            else -> player.sendMessage("Every computer will ask for your password again.")
        }
    }, ctx.game.gameExecutor)
}

/**
 * The most characters on one line of the `::commands` list.
 */
val COMMANDS_LINE_LENGTH = 45

/**
 * A command that automatically generates a list of commands.
 */
cmd("commands") {

    // Load commands from matcher.
    val commandMap = HashMultimap.create<PlayerRights, String>()
    for (key in Matcher.get<CommandEvent, CommandKey>().keys()) {
        commandMap.put(key.rights, key.name)
    }

    // Display them on the quest journal.
    val questJournal = QuestJournalInterface("@dbl@Luna ~ Commands")
    for (rights in PlayerRights.values()) {
        if (rights > plr.rights) {
            break
        }
        questJournal.addLine("@dbl@${rights.formattedName} commands")

        // Several commands per line, so every rank's list fits the journal's 100 lines.
        val line = StringBuilder()
        for (name in commandMap[rights].sorted()) {
            if (line.isNotEmpty() && line.length + name.length + 4 > COMMANDS_LINE_LENGTH) {
                questJournal.addLine(line.toString())
                line.clear()
            }
            line.append(if (line.isEmpty()) "::$name" else ", ::$name")
        }
        if (line.isNotEmpty()) {
            questJournal.addLine(line.toString())
        }
    }

    // And finally, open the quest journal!
    plr.overlays.open(questJournal)
}

/**
 * A command that tells how many players are currently online.
 */
cmd("players") {
    plr.sendMessage("Real players online: ${world.players.count { it != null && !it.isRealBot() }}.")
    plr.sendMessage("Bots online: ${world.bots.onlineCount}.")
}

/**
 * A command that shows how often the player has killed each boss and finished each level of Treasure Trail.
 */
cmd("kc") {
    val counted = CountedBoss.entries.map { it to KillCounts.get(plr, it) }.filter { it.second > 0 }
    val trails = TrailTier.entries.map { it to TrailCounts.get(plr, it) }.filter { it.second > 0 }
    if (counted.isEmpty() && trails.isEmpty()) {
        plr.sendMessage("You have no boss kill counts or finished Treasure Trails yet.")
    } else {
        val questJournal = QuestJournalInterface("@dbl@Kill counts")
        for ((boss, count) in counted) {
            val title = if (boss.counter == "chest") "${boss.title} chests" else boss.title
            questJournal.addLine("$title: @dre@${numF(count)}")
        }
        for ((tier, count) in trails) {
            val level = tier.name.lowercase().replaceFirstChar { it.uppercase() }
            questJournal.addLine("$level Treasure Trails: @dre@${numF(count)}")
        }
        plr.overlays.open(questJournal)
    }
}

/**
 * A command that shows the collection log, as an overview or one page such as `::log kbd`.
 */
cmd("log") {
    CollectionLog.show(plr, args.joinToString(" "))
}
