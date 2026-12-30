package game.skill.fletching.bolts

/**
 * The crossbow bolts that are made by adding feathers to unfinished ones, which are smithed from bars.
 *
 * @property level The Fletching level required.
 * @property exp The Fletching experience for each bolt.
 * @property unfinished The unfinished bolts identifier.
 * @property id The finished bolts identifier.
 * @author cbartram
 */
enum class FeatheredBolt(val level: Int,
                         val exp: Double,
                         val unfinished: Int,
                         val id: Int) {
    IRON(level = 39, exp = 1.5, unfinished = 8031, id = 8026),
    STEEL(level = 46, exp = 3.5, unfinished = 8032, id = 8027),
    MITHRIL(level = 54, exp = 5.0, unfinished = 8033, id = 8028),
    ADAMANT(level = 61, exp = 7.0, unfinished = 8034, id = 8029),
    RUNITE(level = 69, exp = 10.0, unfinished = 8035, id = 8030);

    companion object {

        /**
         * The identifiers of all unfinished bolts. Bots do not smith them, because they neither finish nor fire them.
         */
        val UNFINISHED: Set<Int> = entries.map { it.unfinished }.toSet()
    }
}
