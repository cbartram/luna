package game.skill.slayer

import api.predef.*
import game.skill.slayer.Slayer.activeSlayerTask

/**
 * The Slayer helmet.
 */
val helmet = 7962

// "Check" tells the current task, without contacting a Slayer Master.
item3(helmet) {
    val task = plr.activeSlayerTask
    plr.sendMessage(if (task == null) "You need something new to hunt." else
        "You're currently assigned to kill ${task.task.plural}; only ${task.remaining} more to go.")
}

// "Disassemble" answers until the helmet can be assembled.
item4(helmet) {
    plr.sendMessage("Nothing interesting happens.")
}
