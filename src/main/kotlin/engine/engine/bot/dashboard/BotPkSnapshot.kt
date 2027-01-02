package engine.bot.dashboard

import com.google.common.collect.ImmutableList
import com.google.gson.JsonObject
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind

/**
 * How a player killer fights, and how good it is at it. Nothing in the game tells players that, and the dashboard is only for
 * staff.
 *
 * @property purpose Why it hunts.
 * @property styles The attack styles it uses.
 * @property build The levels it trains for.
 * @property skill Its hidden skill, or `null` for the save of a bot that did not log in since it has one.
 * @author cbartram
 */
data class BotPkSnapshot(val purpose: String, val styles: String, val build: String, val skill: PkSkillSnapshot?) {
    companion object {

        /**
         * Copies how [bot] fights players, or returns `null` if it does not hunt them. Game thread only.
         */
        fun of(bot: Bot): BotPkSnapshot? = bot.preferences.pk?.let { of(it, bot.preferences.pkSkill) }

        /**
         * Reads the same from the saved [preferences] of a bot. Safe to call from any thread.
         */
        internal fun of(preferences: JsonObject?): BotPkSnapshot? {
            val pk = preferences?.get("pk")?.takeIf { it.isJsonObject } ?: return null
            val skill = preferences.get("pkSkill")?.takeIf { it.isJsonObject }
            return of(BotPkPreference.load(pk.asJsonObject), skill?.let { BotPkSkill.load(it.asJsonObject) })
        }

        private fun of(pk: BotPkPreference, skill: BotPkSkill?) =
            BotPkSnapshot(pk.purpose().name, pk.styles().name, pk.build().name, skill?.let { PkSkillSnapshot.of(it) })
    }
}

/**
 * A hidden skill at fighting players.
 *
 * @property kind What sort of fighter the bot is overall.
 * @property level How good it is overall, from 0 to 1.
 * @property fights How many fights against players taught it something.
 * @property areas How good it is at each part of a fight.
 * @author cbartram
 */
data class PkSkillSnapshot(val kind: Kind, val level: Double, val fights: Int, val areas: List<PkAreaSnapshot>) {
    companion object {
        internal fun of(skill: BotPkSkill) = PkSkillSnapshot(skill.kind(), skill.overall(), skill.fights(),
            ImmutableList.copyOf(Area.entries.map { PkAreaSnapshot(it, skill.level(it)) }))
    }
}

/**
 * How good a bot is at one part of a fight against a player.
 *
 * @property level From 0 to 1.
 * @author cbartram
 */
data class PkAreaSnapshot(val name: Area, val level: Double)
