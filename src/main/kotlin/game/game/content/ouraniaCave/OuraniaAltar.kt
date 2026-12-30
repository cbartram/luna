package game.content.ouraniaCave

/**
 * The altar of the Ourania Cave, which turns each pure essence into a rune of a random kind. The chances and the
 * experience are those of the Old School RuneScape wiki.
 *
 * @author cbartram
 */
object OuraniaAltar {

    /**
     * The experience is this many times that of the rune's own altar.
     */
    private const val EXPERIENCE_FACTOR = 1.7

    /**
     * The size of the roll for a rune.
     */
    const val ROLLS = 10_000

    /**
     * The runes that the altar makes, rarest first, with the experience of their own altar.
     */
    enum class OuraniaRune(val id: Int, val experience: Double) {
        SOUL(566, 11.0),
        BLOOD(565, 10.5),
        DEATH(560, 10.0),
        LAW(563, 9.5),
        NATURE(561, 9.0),
        ASTRAL(9075, 8.7),
        CHAOS(562, 8.5),
        COSMIC(564, 8.0),
        BODY(559, 7.5),
        FIRE(554, 7.0),
        EARTH(557, 6.5),
        WATER(555, 6.0),
        MIND(558, 5.5),
        AIR(556, 5.0)
    }

    /**
     * For each level from which on they count, the roll below which each rune of [OuraniaRune] is made.
     */
    private val CHANCES = listOf(
        99 to intArrayOf(900, 2200, 3750, 5200, 6550, 7500, 8100, 8600, 9000, 9300, 9600, 9800, 9900, ROLLS),
        90 to intArrayOf(650, 1650, 3300, 4750, 6100, 7100, 7800, 8400, 8900, 9300, 9600, 9800, 9900, ROLLS),
        80 to intArrayOf(400, 1000, 2450, 3900, 5250, 6300, 7100, 7800, 8400, 8900, 9300, 9600, 9800, ROLLS),
        70 to intArrayOf(200, 700, 1700, 3500, 5000, 6200, 7100, 7800, 8300, 8700, 9100, 9400, 9700, ROLLS),
        60 to intArrayOf(100, 300, 700, 1500, 3050, 4450, 5500, 6450, 7200, 7900, 8500, 9050, 9550, ROLLS),
        50 to intArrayOf(80, 250, 600, 1300, 2650, 4150, 5250, 6250, 7000, 7700, 8350, 8950, 9500, ROLLS),
        40 to intArrayOf(40, 120, 240, 500, 1000, 2000, 4000, 5500, 6500, 7300, 8050, 8750, 9400, ROLLS),
        30 to intArrayOf(20, 60, 120, 250, 500, 1000, 2000, 4000, 5300, 6500, 7600, 8500, 9300, ROLLS),
        20 to intArrayOf(8, 23, 55, 110, 220, 430, 850, 1650, 3250, 4750, 6150, 7500, 8800, ROLLS),
        10 to intArrayOf(3, 9, 21, 45, 85, 145, 225, 400, 1000, 2200, 4600, 6700, 8500, ROLLS),
        1 to intArrayOf(2, 7, 15, 30, 60, 105, 165, 250, 400, 700, 1300, 2500, 5000, ROLLS))

    /**
     * The rune that [roll], from 0 up to [ROLLS], makes at [level].
     */
    fun runeFor(level: Int, roll: Int): OuraniaRune {
        val chances = CHANCES.first { level >= it.first }.second
        return OuraniaRune.values()[chances.indexOfFirst { roll < it }]
    }

    /**
     * The experience for one essence that became [rune].
     */
    fun experienceFor(rune: OuraniaRune) = rune.experience * EXPERIENCE_FACTOR
}
