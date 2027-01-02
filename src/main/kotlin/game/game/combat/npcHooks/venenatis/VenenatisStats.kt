package game.combat.npcHooks.venenatis

import io.luna.game.model.area.Area
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * The numbers of one of the Venenatis spiders and of her den.
 *
 * @param den Where her fight counts. A player outside of it is safe.
 * @param arena The floor that she walks on and that her spiderlings appear on.
 * @param group Whether each of her attacks hits everybody near her, instead of the one player whom she fights.
 * @author cbartram
 */
data class VenenatisStats(val bossId: Int, val spiderlingId: Int, val meleeMax: Int, val rangedMax: Int,
                          val magicMax: Int, val den: Area, val arena: Area, val group: Boolean = false) {

    companion object {

        /**
         * How much harder she hits while a spiderling lives, in percent.
         */
        const val SPIDERLING_BONUS_PERCENT = 20

        /**
         * The part of her strengthened maximum hit that gets through a protection prayer, in percent.
         */
        const val THROUGH_PRAYER_PERCENT = 25
    }

    /**
     * Returns the most that an attack of [style] can deal.
     *
     * @param praying Whether the target uses the protection prayer against [style].
     * @param spiderlings Whether any of her spiderlings lives.
     */
    fun maxHit(style: CombatDamageType, praying: Boolean, spiderlings: Boolean): Int {
        val usual = when (style) {
            CombatDamageType.MELEE -> meleeMax
            CombatDamageType.RANGED -> rangedMax
            else -> magicMax
        }
        val strengthened = if (spiderlings) usual * (100 + SPIDERLING_BONUS_PERCENT) / 100 else usual
        return when {
            !praying -> strengthened
            spiderlings -> strengthened * THROUGH_PRAYER_PERCENT / 100
            else -> 0
        }
    }
}
