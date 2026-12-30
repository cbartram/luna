package game.obj.crossings

import game.content.morUlRek.MorUlRek
import game.content.morUlRek.MorUlRek.morUlRekShown
import api.predef.*
import api.predef.ext.*
import engine.controllers.FeroxEnclave
import game.content.quests.Quest
import game.content.quests.QuestGates
import game.npc.spawn.shantayPass.ShantayPass
import game.skill.agility.Agility
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill

/**
 * What an [AreaCrossing] asks of a player. Going in means from the first end of a lane to the second.
 *
 * Quests that Luna does not have ask for nothing.
 *
 * @author cbartram
 */
internal abstract class CrossingRule {

    /**
     * Whether [plr] meets the rule now, without telling them anything or taking a toll.
     */
    abstract fun allows(plr: Player, entering: Boolean): Boolean

    /**
     * Whether [plr] may cross now, telling them why not. Takes the toll if there is one.
     */
    abstract fun admit(plr: Player, entering: Boolean): Boolean

    /**
     * A rule that asks for [what] without taking anything, and says [refusal] to players who don't have it.
     *
     * @param always Whether it asks on the way out too. Most don't, so that nobody is shut in.
     */
    private class Ask(val refusal: String, val always: Boolean = false, val what: (Player) -> Boolean) : CrossingRule() {
        override fun allows(plr: Player, entering: Boolean) = !entering && !always || what(plr)

        override fun admit(plr: Player, entering: Boolean): Boolean {
            val allowed = allows(plr, entering)
            if (!allowed) {
                plr.sendMessage(refusal)
            }
            return allowed
        }
    }

    companion object {

        /**
         * The coins that a Shantay pass costs.
         */
        const val PASS_PRICE = 5

        /**
         * Everybody may cross.
         */
        val FREE: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = true
            override fun admit(plr: Player, entering: Boolean) = true
        }

        /**
         * Going into the desert takes a Shantay pass, which the guard at the gate sells, and coming back is free.
         */
        val SHANTAY_PASS: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = !entering || plr.inventory.contains(ShantayPass.PASS)

            override fun admit(plr: Player, entering: Boolean): Boolean = when {
                !entering -> true
                plr.inventory.remove(Item(ShantayPass.PASS)) -> {
                    plr.sendMessage("You hand over a Shantay pass.")
                    true
                }
                else -> {
                    plr.sendMessage("You need a Shantay pass to get through this gate. The guard sells them.")
                    false
                }
            }
        }

        /**
         * Meiyerditch's obstacles ask for 25 Agility, which boosts don't count towards.
         */
        val MEIYERDITCH: CrossingRule = Ask("You need an Agility level of 25 to do this.", always = true) {
            it.agility.staticLevel >= 25
        }

        /**
         * Going into the Warriors' Guild takes 130 Attack and Strength together, or 99 in one of them, which boosts
         * don't count towards. Everybody may leave.
         */
        val WARRIORS_GUILD: CrossingRule = Ask("You need a combined Attack and Strength level of 130, or 99 in " +
                                                   "either, to enter the Warriors' Guild.") {
            val attack = it.skill(Skill.ATTACK).staticLevel
            val strength = it.skill(Skill.STRENGTH).staticLevel
            attack + strength >= 130 || attack >= 99 || strength >= 99
        }

        /**
         * The barriers of Ferox Enclave keep out who [FeroxEnclave.mayEnter] does not let in.
         */
        val FEROX_BARRIER: CrossingRule = Ask("You can't pass the barrier while you are fighting or teleblocked.") {
            FeroxEnclave.mayEnter(it)
        }

        /**
         * Both ways take [level] Agility, for shortcuts that nobody needs to get out.
         */
        val MOR_UL_REK: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = !entering || MorUlRek.mayEnter(plr)

            override fun admit(plr: Player, entering: Boolean): Boolean = when {
                !entering -> true
                MorUlRek.mayEnter(plr) -> {
                    plr.morUlRekShown = true
                    true
                }
                else -> {
                    plr.sendMessage("The TzHaar only let those who can show a fire cape into the inner city.")
                    false
                }
            }
        }

        fun agility(level: Int): CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = plr.agility.level >= level
            override fun admit(plr: Player, entering: Boolean) = Agility.checkLevel(plr, level)
        }

        /**
         * Going in takes [level] Agility. Coming out takes none, so that nobody is shut in once a boost runs out.
         */
        fun agilityToEnter(level: Int): CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = !entering || plr.agility.level >= level
            override fun admit(plr: Player, entering: Boolean) = !entering || Agility.checkLevel(plr, level)
        }

        /**
         * Going in to the hole of the God Wars Dungeon takes 60 Strength, which a potion may give. Coming out takes
         * none.
         */
        val GOD_WARS_BOULDER: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) = !entering || plr.strength.level >= 60

            override fun admit(plr: Player, entering: Boolean): Boolean {
                val allowed = allows(plr, entering)
                if (!allowed) {
                    plr.sendMessage("You need a Strength level of 60 to move this boulder.")
                }
                return allowed
            }
        }

        /**
         * Jumping the pillar of the Corsair Cove Dungeon to the northern caves, which have the mine of the resource
         * area, takes 15 Agility and Dragon Slayer. Coming back takes nothing.
         */
        val CORSAIR_PILLAR: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) =
                !entering || QuestGates.passes(plr, Quest.DRAGON_SLAYER) && plr.agility.level >= 15

            override fun admit(plr: Player, entering: Boolean): Boolean = when {
                !entering -> true
                !QuestGates.passes(plr, Quest.DRAGON_SLAYER) -> {
                    plr.sendMessage("You need to complete the Dragon Slayer quest to jump to this pillar.")
                    false
                }
                else -> Agility.checkLevel(plr, 15)
            }
        }

        /**
         * Going into the resource area of Corsair Cove takes 30 Agility and Dragon Slayer.
         */
        val RESOURCE_AREA: CrossingRule = object : CrossingRule() {
            override fun allows(plr: Player, entering: Boolean) =
                !entering || QuestGates.passes(plr, Quest.DRAGON_SLAYER) && plr.agility.level >= 30

            override fun admit(plr: Player, entering: Boolean): Boolean = when {
                !entering -> true
                !QuestGates.passes(plr, Quest.DRAGON_SLAYER) -> {
                    plr.sendMessage("You need to complete the Dragon Slayer quest to climb these rocks.")
                    false
                }
                else -> Agility.checkLevel(plr, 30)
            }
        }
    }
}
