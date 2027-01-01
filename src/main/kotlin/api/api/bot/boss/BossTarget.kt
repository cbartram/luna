package api.bot.boss

import api.bot.zone.SubZone

/**
 * Supported shared boss destinations and their separate solo and group admission thresholds.
 * Readiness supplements real equipment, Hitpoints and supplies rather than replacing those checks.
 *
 * @property zone Native encounter footprint used for travel and local attendance.
 * @property soloReadiness Minimum combat readiness for an independent outing, or `null` if bots only go in a party.
 * @property groupReadiness Minimum combat readiness for an outing supported by nearby bots, or `null` if bots only go
 *   alone.
 * @property companions How many other bots a party needs beside its host.
 * @property bossNpcNames Exact configured NPC names for the encounter.
 * @author lare96
 */
enum class BossTarget(val zone: SubZone, val soloReadiness: Int?, val groupReadiness: Int?, val companions: Int,
                      val bossNpcNames: Set<String>) {
    MOLE(SubZone.GIANT_MOLE_LAIR, 100, 65, 3, setOf("Giant Mole")),
    KBD(SubZone.KBD_LAIR, null, 80, 3, setOf("King black dragon")),
    CHAOS_ELEMENTAL(SubZone.CHAOS_ELEMENTAL_WILDERNESS, null, 80, 3, setOf("Chaos Elemental")),
    KALPHITE_QUEEN(SubZone.KALPHITE_QUEEN, null, 95, 4, setOf("Kalphite Queen")),
    SCURRIUS(SubZone.SCURRIUS_LAIR, 75, 45, 2, setOf("Scurrius")),
    CRAZY_ARCHAEOLOGIST(SubZone.CRAZY_ARCHAEOLOGIST_RUINS, 70, null, 0, setOf("Crazy archaeologist")),
    CHAOS_FANATIC(SubZone.CHAOS_FANATIC_CAMP, 60, null, 0, setOf("Chaos Fanatic"));

    /**
     * What players call the boss.
     */
    val displayName: String get() = when (this) {
        MOLE -> "Giant Mole"
        KBD -> "KBD"
        CHAOS_ELEMENTAL -> "Chaos Elemental"
        KALPHITE_QUEEN -> "Kalphite Queen"
        SCURRIUS -> "Scurrius"
        CRAZY_ARCHAEOLOGIST -> "Crazy archaeologist"
        CHAOS_FANATIC -> "Chaos Fanatic"
    }

    companion object {

        /**
         * The lairs of every boss here.
         */
        val ZONES: Set<SubZone> = entries.mapTo(HashSet()) { it.zone }
    }
}
