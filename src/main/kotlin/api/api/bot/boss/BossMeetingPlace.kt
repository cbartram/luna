package api.bot.boss

import api.bot.zone.SubZone
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * Where the members of a boss party gather before they set off.
 *
 * @property name What players call the place, as it reads after "at".
 * @property position The tile that members walk to.
 * @property area Where a member counts as arrived.
 * @property bank The bank that this place is, or `null` for any other place.
 * @author cbartram
 */
class BossMeetingPlace private constructor(val name: String, val position: Position, val area: Area,
                                           val bank: SubZone?) {
    companion object {
        /**
         * How far from its tile a place that is no bank reaches.
         */
        const val RADIUS = 7

        /**
         * The banks where parties meet.
         */
        val BANKS = listOf(SubZone.VARROCK_EAST_BANK, SubZone.HOME, SubZone.EDGEVILLE_MAIN,
            SubZone.FALADOR_EAST_BANK, SubZone.AL_KHARID_BANK)

        /**
         * Returns the meeting place at one of the [BANKS].
         */
        fun of(bank: SubZone) = BossMeetingPlace(nameOf(bank), bank.inside, bank.area, bank)

        /**
         * Returns a meeting place around [position], on the floor of that tile.
         */
        fun around(position: Position, name: String) =
            BossMeetingPlace(name, position, Area.of(position, RADIUS, position.z), null)

        private fun nameOf(bank: SubZone): String = when (bank) {
            SubZone.FALADOR_EAST_BANK -> "Falador east bank"
            SubZone.EDGEVILLE_MAIN -> "Edgeville bank"
            SubZone.HOME -> "Varrock west bank"
            SubZone.AL_KHARID_BANK -> "Al Kharid bank"
            SubZone.VARROCK_EAST_BANK -> "Varrock east bank"
            else -> error("$bank is no meeting bank.")
        }
    }
}
