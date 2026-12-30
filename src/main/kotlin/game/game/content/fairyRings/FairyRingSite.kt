package game.content.fairyRings

import game.content.quests.Quest
import io.luna.game.model.Position

/**
 * The fairy rings of the Old School game whose places exist in this map. A player travels onto the ring tile.
 *
 * Old School codes with no place here lead to squares or to open sea (AIR, AIS, AJP, AKR, BIP, BJP, BKQ, BLQ,
 * BLS, CIR, CIS, CJQ, CKP, CKQ, DIP, DIR, DJR, DLP, DLS), or their ring tile is taken (ALP by a wall, CKR by a
 * plant).
 *
 * @param title What the travel log calls the place.
 * @param ring Where the ring stands.
 * @param ringOnly If the place cannot be left on foot, so that the way to Zanaris is open without a staff.
 * @param quest The quest of the place, which counts only while quest gates are on.
 *
 * @author cbartram
 */
enum class FairyRingSite(val title: String,
                         val ring: Position,
                         val ringOnly: Boolean = false,
                         val quest: Quest? = null) {

    AIQ("Mudskipper Point", Position(2996, 3114)),
    AJQ("Caves south of Dorgesh Kaan", Position(2735, 5221), quest = Quest.LOST_TRIBE),
    AJR("Slayer cave by Rellekka", Position(2780, 3613)),
    AJS("Penguin island", Position(2500, 3896), ringOnly = true),
    AKP("Necropolis", Position(3284, 2706), ringOnly = true),
    AKQ("Piscatoris Hunter area", Position(2319, 3619)),
    AKS("Feldip Hunter area", Position(2571, 2956)),
    ALR("Abyssal Area", Position(3059, 4875), ringOnly = true),
    ALQ("Haunted Woods", Position(3597, 3495)),
    ALS("McGrubor's Wood", Position(2644, 3495)),
    BIQ("Kalphite Hive", Position(3251, 3095)),
    BIS("Ardougne Zoo unicorns", Position(2635, 3266), ringOnly = true),
    BJR("Realm of the Fisher King", Position(2650, 4730), ringOnly = true),
    BJS("Island by Zul-Andra", Position(2150, 3070), ringOnly = true, quest = Quest.REGICIDE),
    BKP("South of Castle Wars", Position(2385, 3035)),
    BKR("Mort Myre Swamp", Position(3469, 3431)),
    BKS("Zanaris", Position(2412, 4434)),
    BLP("TzHaar area", Position(2437, 5126)),
    BLR("Legends' Guild", Position(2740, 3351)),
    CIP("Miscellania", Position(2513, 3884), quest = Quest.FREMENNIK_TRIALS),
    CIQ("North-west of Yanille", Position(2528, 3127)),
    CJR("Sinclair Mansion", Position(2705, 3576)),
    CKS("Canifis", Position(3447, 3470)),
    CLP("Draynor island", Position(3082, 3206), ringOnly = true),
    CLR("Ape Atoll", Position(2740, 2738), ringOnly = true, quest = Quest.MONKEY_MADNESS),
    CLS("Jungle spiders by Yanille", Position(2682, 3081)),
    DIS("Wizards' Tower", Position(3108, 3149)),
    DJP("Tower of Life", Position(2658, 3230)),
    DKP("Musa Point glider", Position(2900, 3111)),
    DKR("Edgeville", Position(3129, 3496)),
    DKS("Rellekka Hunter area", Position(2744, 3719)),
    DLQ("North of Nardah", Position(3423, 3016)),
    DLR("Island in the Poison Waste", Position(2213, 3099), ringOnly = true);

    /**
     * The three letters that are dialled.
     */
    val code: String get() = name

    companion object {

        /**
         * The ring that the option "Zanaris" leads to.
         */
        val ZANARIS = BKS

        /**
         * Where the ring of the Zanaris market leads, behind the Al Kharid bank.
         */
        val MARKET_EXIT = Position(3260, 3171)

        /**
         * The site of [code].
         */
        fun of(code: String): FairyRingSite? = entries.firstOrNull { it.name == code }

        /**
         * The site of the ring at [position].
         */
        fun at(position: Position): FairyRingSite? = entries.firstOrNull { it.ring == position }
    }
}
