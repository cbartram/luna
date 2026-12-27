package game.skill.herblore.makePotion

import io.luna.game.model.item.Item

/**
 * A potion mixed from ingredients other than one unfinished potion and one secondary. These are not among the
 * [FinishedPotion] recipes, which bots make and trade for.
 *
 * @property product The potion that is made.
 * @property materials Everything that is consumed.
 * @property level Current Herblore level required to mix the potion.
 * @property exp Herblore experience awarded for each potion.
 * @property message What the player is told after mixing.
 *
 * @author cbartram
 */
class MixedPotion(val product: Int,
                  val materials: List<Item>,
                  val level: Int,
                  val exp: Double,
                  val message: String) {

    companion object {

        const val AMYLASE_CRYSTAL = 7972
        private const val TORSTOL = 269
        private const val TORSTOL_UNF = 111
        private const val STAMINA_LEVEL = 77
        private const val STAMINA_DOSE_EXP = 25.5
        private const val SUPER_COMBAT = 7993
        private const val SUPER_COMBAT_LEVEL = 90
        private const val SUPER_COMBAT_EXP = 150.0

        /**
         * The four dose Super attack, Super strength and Super defence.
         */
        val SUPER_POTIONS = listOf(2436, 2440, 2442)

        /**
         * A stamina potion for each dose of super energy, which takes one amylase crystal for each dose.
         */
        val STAMINA: Map<Int, MixedPotion> = listOf(
            Triple(3022, 7991, 1),
            Triple(3020, 7989, 2),
            Triple(3018, 7987, 3),
            Triple(3016, 7985, 4)
        ).associate { (superEnergy, stamina, doses) ->
            superEnergy to MixedPotion(stamina, listOf(Item(superEnergy), Item(AMYLASE_CRYSTAL, doses)),
                                       STAMINA_LEVEL, STAMINA_DOSE_EXP * doses,
                                       "You mix the amylase crystals into your potion.")
        }

        /**
         * The super combat potion, by the form of torstol that goes into it.
         */
        val SUPER_COMBATS: Map<Int, MixedPotion> = listOf(TORSTOL, TORSTOL_UNF).associateWith { torstol ->
            MixedPotion(SUPER_COMBAT, SUPER_POTIONS.map { Item(it) } + Item(torstol), SUPER_COMBAT_LEVEL,
                        SUPER_COMBAT_EXP, "You mix the torstol and the super potions together.")
        }
    }
}
