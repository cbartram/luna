package api.killcount

import io.luna.util.parser.impl.ImportedNpcs

/**
 * The bosses whose kills are counted for each player. These are the bosses that have a kill count in Old School.
 *
 * Counts are saved by [key], so a boss keeps them when the number of its NPC changes.
 *
 * @property key The name of the boss in character files.
 * @property title What the chatbox calls the boss.
 * @property npcs The NPCs whose death is a kill of the boss. Only the last form of a boss that has phases is listed,
 * and every form of one that can die in any of them.
 * Empty for a count that is not taken from a death.
 * @property sharedByFighters Whether every player in the fight gets the count, and not just the owner of the loot.
 * @property loot How the fighters split the loot by their damage, or `null` if it has one owner. Everybody who gets loot gets
 * the count.
 * @property counter What is counted, as the chatbox says it.
 * @author cbartram
 */
enum class CountedBoss(val key: String,
                       val title: String,
                       val npcs: Set<Int>,
                       val sharedByFighters: Boolean = false,
                       val loot: LootShare? = null,
                       val counter: String = "kill") {
    ARTIO("artio", "Artio", setOf(ImportedNpcs.npc(11992))),
    BARROWS("barrows_chests", "Barrows", emptySet(), counter = "chest"),
    CALVARION("calvarion", "Calvar'ion", setOf(ImportedNpcs.npc(11994))),
    CALLISTO("callisto", "Callisto", setOf(ImportedNpcs.npc(6609)), loot = LootShare()),
    CHAOS_ELEMENTAL("chaos_elemental", "Chaos Elemental", setOf(3200)),
    CRAZY_ARCHAEOLOGIST("crazy_archaeologist", "Crazy archaeologist", setOf(ImportedNpcs.npc(6618))),
    CHAOS_FANATIC("chaos_fanatic", "Chaos Fanatic", setOf(ImportedNpcs.npc(6619))),
    DAGANNOTH_PRIME("dagannoth_prime", "Dagannoth Prime", setOf(2882)),
    DAGANNOTH_REX("dagannoth_rex", "Dagannoth Rex", setOf(2883)),
    DAGANNOTH_SUPREME("dagannoth_supreme", "Dagannoth Supreme", setOf(2881)),
    GIANT_MOLE("giant_mole", "Giant Mole", setOf(3340)),
    KALPHITE_QUEEN("kalphite_queen", "Kalphite Queen", setOf(1160, 3836)),
    KING_BLACK_DRAGON("king_black_dragon", "King Black Dragon", setOf(50)),
    SCURRIUS("scurrius", "Scurrius", setOf(ImportedNpcs.npc(7221)), sharedByFighters = true),
    SPINDEL("spindel", "Spindel", setOf(ImportedNpcs.npc(11998))),
    TZTOK_JAD("tztok_jad", "TzTok-Jad", setOf(2745)),
    VENENATIS("venenatis", "Venenatis", setOf(ImportedNpcs.npc(6610)), loot = LootShare()),
    VETION("vetion", "Vet'ion", setOf(ImportedNpcs.npc(6612)), loot = LootShare()), // His second form.
    ZULRAH("zulrah", "Zulrah", setOf(ImportedNpcs.npc(2042), ImportedNpcs.npc(2043), ImportedNpcs.npc(2044)));

    companion object {
        private val BY_NPC = entries.flatMap { boss -> boss.npcs.map { it to boss } }.toMap()

        /**
         * Returns the boss whose kill the death of the NPC [id] is, or `null` if its kills are not counted.
         */
        fun of(id: Int): CountedBoss? = BY_NPC[id]
    }
}
