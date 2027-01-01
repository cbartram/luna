package game.obj.entrances

import game.obj.crossings.ImportedObjects
import game.obj.entrances.EntranceLanding.Companion.across
import game.obj.entrances.EntranceLanding.Companion.acrossNorth
import game.obj.entrances.EntranceLanding.Companion.near
import game.obj.entrances.EntranceLanding.Companion.row
import game.obj.entrances.EntranceLanding.Companion.shift
import game.obj.entrances.EntranceLanding.Companion.tile
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Cave and dungeon entrances and exits that take the player somewhere when clicked. Entrances that need an item, a
 * fee, a skill level or a choice are handled in their own scripts instead.
 *
 * Quest requirements aren't checked because Luna doesn't have that content yet; the entrances that need one say so in
 * a TODO.
 *
 * @param id The object.
 * @param landing Where it takes the player.
 * @param message The message sent when it's used, if any.
 * @param delay How many ticks after [message] the player moves.
 * @param arrival The message sent once the player arrives, if any.
 * @param animation The animation played when it's used, if any.
 * @param arriveDelay Whether to wait a tick first if the player has only just walked up to it.
 * @param face The direction to face after arriving, if any.
 * @param position Where the object is, for objects that lead somewhere different from each spot. `null` if it leads
 * to [landing] from everywhere.
 * @param useFrom Canonical interaction tiles when ordinary adjacent tiles are isolated decorations or omit a valid side.
 *
 * @author TheLining
 */
enum class Entrance(val id: Int,
                    val landing: EntranceLanding,
                    val message: String? = null,
                    val delay: Int = 0,
                    val arrival: String? = null,
                    val animation: Int? = null,
                    val arriveDelay: Boolean = false,
                    val face: Direction? = null,
                    val position: Position? = null,
                    val useFrom: List<Position> = emptyList()) {

    // Wilderness God Wars Dungeon: the cave into the empty cavern, and the crevices out of it and down to the armies.
    WILDERNESS_GOD_WARS_IN(id = ImportedObjects.number(26766), landing = tile(3065, 10159, 3)),
    WILDERNESS_GOD_WARS_OUT(id = ImportedObjects.number(26767), landing = tile(3017, 3740),
                            position = Position(3065, 10160, 3),
                            useFrom = listOf(Position(3065, 10159, 3))),
    WILDERNESS_GOD_WARS_SOUTH_DOWN(id = ImportedObjects.number(26767), landing = tile(3062, 10130),
                                   position = Position(3066, 10142, 3),
                                   useFrom = listOf(Position(3066, 10143, 3))),
    WILDERNESS_GOD_WARS_NORTH_DOWN(id = ImportedObjects.number(26767), landing = tile(3034, 10158),
                                   position = Position(3049, 10165, 3),
                                   useFrom = listOf(Position(3050, 10165, 3))),
    WILDERNESS_GOD_WARS_SOUTH_UP(id = ImportedObjects.number(26769), landing = tile(3066, 10143, 3),
                                 position = Position(3062, 10131),
                                 useFrom = listOf(Position(3062, 10130))),
    WILDERNESS_GOD_WARS_NORTH_UP(id = ImportedObjects.number(26769), landing = tile(3050, 10165, 3),
                                 position = Position(3035, 10158),
                                 useFrom = listOf(Position(3034, 10158))),

    // Karamja Volcano.
    KARAMJA_VOLCANO_DOWN(id = 492, landing = shift(0, 6400), message = "You climb down through the pot hole.",
                         arriveDelay = true),
    KARAMJA_VOLCANO_UP(id = 1764, landing = tile(2856, 3167), message = "You climb up the hanging rope...",
                       delay = 3, arrival = "You appear on the volcano rim."),

    // TzHaar City, from the Karamja Volcano dungeon.
    TZHAAR_CITY_IN(id = 9358, landing = tile(2480, 5174), message = "You walk through the passage...", delay = 1),
    TZHAAR_CITY_OUT(id = 9359, landing = tile(2862, 9572), message = "You walk through the passage...", delay = 1),

    // The Corsair Cove Dungeon: the hole beside the town, the cave from the resource area, the Mythic Statue of the
    // Myths' Guild and the cave of the Wrath Altar island, each with its way back.
    CORSAIR_COVE_HOLE(id = ImportedObjects.number(31791), landing = tile(2012, 9004, 1), animation = 827, delay = 1),
    CORSAIR_COVE_VINE_LADDER(id = ImportedObjects.number(31790), landing = tile(2523, 2860), animation = 828,
                             delay = 1),
    CORSAIR_COVE_CAVE_IN(id = ImportedObjects.number(31766), landing = tile(1971, 9035, 1)),
    CORSAIR_COVE_CAVE_OUT(id = ImportedObjects.number(31806), landing = tile(2483, 2889)),
    MYTHIC_STATUE_IN(id = ImportedObjects.number(31626), landing = tile(1936, 9009, 1)),
    MYTHIC_STATUE_LADDER(id = ImportedObjects.number(32205), landing = tile(2457, 2849), animation = 828, delay = 1),
    WRATH_ISLAND_CAVE_IN(id = ImportedObjects.number(31606), landing = tile(1939, 8968, 1)),
    WRATH_ISLAND_CAVE_OUT(id = ImportedObjects.number(31807), landing = tile(2445, 2818)),

    // Crandor, the hole down into Elvarg's lair and the rope back up (Dragon Slayer).
    CRANDOR_DOWN(id = 2609, landing = tile(2833, 9658)),
    CRANDOR_UP(id = 2610, landing = tile(2833, 3254)),

    // Tarn's Lair, from the new passage of the Abandoned Mine and between its rooms. The passage to Tarn's own room, which
    // is not open yet, is in tarnsLair.kts.
    TARN_3424_9661(id = ImportedObjects.number(15833), landing = tile(3166, 4547), position = Position(3424, 9661)),
    TARN_3166_4546(id = ImportedObjects.number(20482), landing = tile(3424, 9660), position = Position(3166, 4546)),
    TARN_3158_4553(id = ImportedObjects.number(16132), landing = tile(3158, 4557, 1),
                   position = Position(3158, 4553)),
    TARN_3158_4556_1(id = ImportedObjects.number(17098), landing = tile(3158, 4552),
                     position = Position(3158, 4556, 1)),
    TARN_3175_4561_1(id = ImportedObjects.number(20516), landing = tile(3179, 4561),
                     position = Position(3175, 4561, 1)),
    TARN_3178_4561(id = ImportedObjects.number(20515), landing = tile(3174, 4561, 1),
                   position = Position(3178, 4561)),
    TARN_3195_4571(id = ImportedObjects.number(20517), landing = tile(3195, 4575, 1),
                   position = Position(3195, 4571)),
    TARN_3195_4574_1(id = ImportedObjects.number(20518), landing = tile(3195, 4570),
                     position = Position(3195, 4574, 1)),
    TARN_3186_4584_1(id = ImportedObjects.number(20522), landing = tile(3186, 4578, 2),
                     position = Position(3186, 4584, 1)),
    TARN_3186_4579_2(id = ImportedObjects.number(20521), landing = tile(3186, 4585, 1),
                     position = Position(3186, 4579, 2)),
    TARN_3184_4584_1(id = ImportedObjects.number(20512), landing = tile(3184, 4579),
                     position = Position(3184, 4584, 1)),
    TARN_3184_4580(id = ImportedObjects.number(20511), landing = tile(3184, 4585, 1),
                   position = Position(3184, 4580)),
    TARN_3184_4570(id = ImportedObjects.number(20510), landing = tile(3184, 4566, 1),
                   position = Position(3184, 4570)),
    TARN_3184_4567_1(id = ImportedObjects.number(20509), landing = tile(3184, 4571),
                     position = Position(3184, 4567, 1)),
    TARN_3184_4553(id = ImportedObjects.number(16132), landing = tile(3184, 4557, 1),
                   position = Position(3184, 4553)),
    TARN_3184_4556_1(id = ImportedObjects.number(17098), landing = tile(3184, 4552),
                     position = Position(3184, 4556, 1)),
    TARN_3158_4564_1(id = ImportedObjects.number(18308), landing = tile(3158, 4568, 2),
                     position = Position(3158, 4564, 1)),
    TARN_3158_4567_2(id = ImportedObjects.number(18973), landing = tile(3158, 4563, 1),
                     position = Position(3158, 4567, 2)),
    TARN_3171_4569_1(id = ImportedObjects.number(17098), landing = tile(3167, 4569),
                     position = Position(3171, 4569, 1)),
    TARN_3168_4569(id = ImportedObjects.number(16132), landing = tile(3172, 4569, 1),
                   position = Position(3168, 4569)),
    TARN_3163_4564(id = ImportedObjects.number(20489), landing = tile(3163, 4560), position = Position(3163, 4564)),
    TARN_3163_4561(id = ImportedObjects.number(20490), landing = tile(3163, 4565), position = Position(3163, 4561)),
    TARN_3160_4559(id = ImportedObjects.number(20491), landing = tile(3155, 4559), position = Position(3160, 4559)),
    TARN_3156_4559(id = ImportedObjects.number(20492), landing = tile(3161, 4559), position = Position(3156, 4559)),
    TARN_3147_4548(id = ImportedObjects.number(16132), landing = tile(3143, 4548, 1),
                   position = Position(3147, 4548)),
    TARN_3144_4548_1(id = ImportedObjects.number(17098), landing = tile(3148, 4548),
                     position = Position(3144, 4548, 1)),
    TARN_3141_4551_1(id = ImportedObjects.number(18308), landing = tile(3141, 4555, 2),
                     position = Position(3141, 4551, 1)),
    TARN_3141_4554_2(id = ImportedObjects.number(18973), landing = tile(3141, 4550, 1),
                     position = Position(3141, 4554, 2)),
    TARN_3141_4561_2(id = ImportedObjects.number(20497), landing = tile(3141, 4565, 1),
                     position = Position(3141, 4561, 2)),
    TARN_3141_4564_1(id = ImportedObjects.number(20498), landing = tile(3141, 4560, 2),
                     position = Position(3141, 4564, 1)),
    TARN_3144_4567_1(id = ImportedObjects.number(20499), landing = tile(3144, 4571, 2),
                     position = Position(3144, 4567, 1)),
    TARN_3144_4570_2(id = ImportedObjects.number(20500), landing = tile(3144, 4566, 1),
                     position = Position(3144, 4570, 2)),
    TARN_3144_4578_2(id = ImportedObjects.number(20501), landing = tile(3144, 4582, 1),
                     position = Position(3144, 4578, 2)),
    TARN_3144_4581_1(id = ImportedObjects.number(20502), landing = tile(3144, 4577, 2),
                     position = Position(3144, 4581, 1)),
    TARN_3147_4583_1(id = ImportedObjects.number(20503), landing = tile(3151, 4583),
                     position = Position(3147, 4583, 1)),
    TARN_3150_4583(id = ImportedObjects.number(20504), landing = tile(3146, 4583, 1),
                   position = Position(3150, 4583)),
    TARN_3162_4577(id = ImportedObjects.number(20505), landing = tile(3166, 4577), position = Position(3162, 4577)),
    TARN_3165_4577(id = ImportedObjects.number(20506), landing = tile(3161, 4577), position = Position(3165, 4577)),
    TARN_3171_4577(id = ImportedObjects.number(20514), landing = tile(3175, 4577, 1),
                   position = Position(3171, 4577)),
    TARN_3174_4577_1(id = ImportedObjects.number(20513), landing = tile(3170, 4577),
                     position = Position(3174, 4577, 1)),
    TARN_3177_4577_1(id = ImportedObjects.number(18308), landing = tile(3181, 4577, 2),
                     position = Position(3177, 4577, 1)),
    TARN_3180_4577_2(id = ImportedObjects.number(19029), landing = tile(3176, 4577, 1),
                     position = Position(3180, 4577, 2)),
    TARN_3190_4577_2(id = ImportedObjects.number(20520), landing = tile(3194, 4577, 1),
                     position = Position(3190, 4577, 2)),
    TARN_3193_4577_1(id = ImportedObjects.number(20519), landing = tile(3189, 4577, 2),
                     position = Position(3193, 4577, 1)),
    TARN_3168_4580(id = ImportedObjects.number(20523), landing = tile(3168, 4586), position = Position(3168, 4580)),
    TARN_3168_4585(id = ImportedObjects.number(20524), landing = tile(3168, 4579), position = Position(3168, 4585)),
    TARN_3168_4593(id = ImportedObjects.number(20532), landing = tile(3168, 4597), position = Position(3168, 4593)),
    TARN_3168_4596(id = ImportedObjects.number(20531), landing = tile(3168, 4592), position = Position(3168, 4596)),
    TARN_3159_4598(id = ImportedObjects.number(20530), landing = tile(3149, 4598), position = Position(3159, 4598)),
    TARN_3150_4598(id = ImportedObjects.number(20529), landing = tile(3160, 4598), position = Position(3150, 4598)),
    TARN_3145_4593(id = ImportedObjects.number(20528), landing = tile(3145, 4589, 1),
                   position = Position(3145, 4593)),
    TARN_3145_4590_1(id = ImportedObjects.number(20527), landing = tile(3145, 4594),
                     position = Position(3145, 4590, 1)),
    TARN_3162_4589_1(id = ImportedObjects.number(20526), landing = tile(3166, 4589),
                     position = Position(3162, 4589, 1)),
    TARN_3165_4589(id = ImportedObjects.number(20525), landing = tile(3161, 4589, 1),
                   position = Position(3165, 4589)),
    TARN_3176_4598_1(id = ImportedObjects.number(20535), landing = tile(3179, 4598, 1),
                     position = Position(3176, 4598, 1)),
    TARN_3178_4598_1(id = ImportedObjects.number(20536), landing = tile(3175, 4598, 1),
                     position = Position(3178, 4598, 1)),
    TARN_3193_4598_1(id = ImportedObjects.number(17098), landing = tile(3189, 4598),
                     position = Position(3193, 4598, 1)),
    TARN_3190_4598(id = ImportedObjects.number(16132), landing = tile(3194, 4598, 1),
                   position = Position(3190, 4598)),
    TARN_3185_4602(id = ImportedObjects.number(20539), landing = tile(3149, 4644), position = Position(3185, 4602)),
    TARN_3149_4643(id = ImportedObjects.number(15771), landing = tile(3185, 4601), position = Position(3149, 4643)),
    TARN_3152_4597_1(id = ImportedObjects.number(20534), landing = tile(3155, 4597, 1),
                     position = Position(3152, 4597, 1)),
    TARN_3154_4597_1(id = ImportedObjects.number(20533), landing = tile(3151, 4597, 1),
                     position = Position(3154, 4597, 1)),

    // Fremennik Slayer Dungeon.
    FREMENNIK_SLAYER_DUNGEON_IN(id = 4499, landing = tile(2808, 10002)),
    FREMENNIK_SLAYER_DUNGEON_OUT(id = 4500, landing = tile(2796, 3615)),

    // Falador, the rope out of the Giant Mole's lair, up to the well south of the White Knights' Castle.
    GIANT_MOLE_LAIR_ROPE(id = 12230, landing = tile(2985, 3316), delay = 2, animation = 828),

    // Kalphite Lair and the Kalphite Queen's chamber, once a rope is tied to the entrance.
    KALPHITE_LAIR_IN(id = 3828, landing = tile(3484, 9510, 2)),
    KALPHITE_LAIR_OUT(id = 3829, landing = tile(3226, 3108)),
    KALPHITE_QUEEN_IN(id = 3831, landing = tile(3508, 9493)),
    KALPHITE_QUEEN_OUT(id = 3832, landing = tile(3508, 9497, 2)),

    // The Kalphite Cave south east of the Shantay Pass, and the crevice back out.
    KALPHITE_CAVE_IN(id = ImportedObjects.number(30180), landing = tile(3305, 9497)),
    KALPHITE_CAVE_OUT(id = ImportedObjects.number(26712), landing = tile(3321, 3122)),

    // The Wilderness Slayer Cave: the stairs of its two entrances, and the openings back up.
    WILDERNESS_SLAYER_CAVE_SOUTH_IN(id = ImportedObjects.number(40388), landing = tile(3385, 10052), delay = 1),
    WILDERNESS_SLAYER_CAVE_SOUTH_OUT(id = ImportedObjects.number(40389), landing = tile(3259, 3663), delay = 1),
    WILDERNESS_SLAYER_CAVE_NORTH_IN(id = ImportedObjects.number(40390), landing = tile(3406, 10145), delay = 1),
    WILDERNESS_SLAYER_CAVE_NORTH_OUT(id = ImportedObjects.number(40391), landing = tile(3293, 3749), delay = 1),

    // Lumbridge Swamp Caves: the rope back up, and the tunnels to the Tears of Guthix cave.
    LUMBRIDGE_SWAMP_CAVES_UP(id = 5946, landing = shift(0, -6400), delay = 1, animation = 828),
    TEARS_OF_GUTHIX_TUNNEL_IN(id = 6659, landing = tile(3219, 9532, 2), delay = 1),
    TEARS_OF_GUTHIX_TUNNEL_OUT(id = 6658, landing = tile(3226, 9542), delay = 1),

    // Tears of Guthix, the rocks down to Juna and the one-way rocks back from the far side.
    TEARS_OF_GUTHIX_ROCKS(id = 6673, landing = across(3239, 3241, 2), delay = 3),
    TEARS_OF_GUTHIX_FAR_ROCKS(id = 6672, landing = tile(3240, 9498, 2), delay = 3),

    EVIL_CHICKEN_LAIR_EXIT(id = EvilChickenLair.PORTAL, landing = EvilChickenLair.exitLanding),

    // The Lost Tribe's tunnel into the Lumbridge Swamp Caves.
    LOST_TRIBE_TUNNEL(id = 6912, landing = acrossNorth(9600, 9604), delay = 3),

    // Smoke Dungeon, under the well near Pollnivneach.
    SMOKE_DUNGEON_DOWN(id = 6279, landing = tile(3206, 9379), delay = 1, animation = 827),
    SMOKE_DUNGEON_UP(id = 6439, landing = tile(3310, 2961), delay = 1, animation = 828),

    // The Asgarnian Ice Dungeon's skeletal wyvern cave.
    WYVERN_CAVE_IN(id = 10596, landing = row(9555)),
    WYVERN_CAVE_OUT(id = 10595, landing = row(9562)),

    // The icy steps between the skeletal wyverns of the Asgarnian Ice Dungeon and their upper area.
    ICE_DUNGEON_STEPS(id = ImportedObjects.number(8729), landing = acrossNorth(9555, 9557), delay = 1,
                      animation = 828),

    // Waterbirth Island Dungeon, and the cave back down from Askeladden's hill.
    WATERBIRTH_DUNGEON_IN(id = 8929, landing = tile(2442, 10146)),
    WATERBIRTH_HILL_CAVE(id = 8930, landing = tile(2545, 10143)),

    // Burthorpe, out of the Rogues' Den to the pub.
    ROGUES_DEN_OUT(id = 7258, landing = tile(2906, 3537), message = "You walk through the passage...", delay = 1,
                   useFrom = listOf(Position(3061, 4985, 1))),

    // Entrana dungeon's magic door, out to the Wilderness.
    ENTRANA_DUNGEON_OUT(id = 2407, landing = tile(3250, 3772), message = "You feel the world around you dissolve...",
                        face = Direction.NORTH, useFrom = listOf(Position(2873, 9750))),

    // East Ardougne, the cave into the sewers (Hazeel Cult).
    ARDOUGNE_SEWERS_IN(id = 2852, landing = tile(2570, 9682), message = "You enter the cave."),

    // The tunnels between Rellekka, Trollweiss Mountain and the cave outside Keldagrim.
    RELLEKKA_TUNNEL_IN(id = 5008, landing = tile(2773, 10162)),
    RELLEKKA_TUNNEL_OUT(id = 5014, landing = tile(2730, 3713), useFrom = listOf(Position(2773, 10162))),
    TROLLWEISS_TUNNEL_IN(id = 5012, landing = tile(2799, 10134)),
    TROLLWEISS_TUNNEL_OUT(id = 5013, landing = tile(2797, 3719)),
    KELDAGRIM_CAVE_IN(id = 5973, landing = tile(2838, 10124)),
    KELDAGRIM_CAVE_OUT(id = 5998, landing = tile(2778, 10161), useFrom = listOf(Position(2838, 10124))),

    // Priest in Peril's Holy barrier. Its eastern trapdoor is the way back into the basement.
    PATERDOMUS_HOLY_BARRIER(id = 3443, landing = tile(3423, 3485), message = "You pass through the holy barrier.",
                           useFrom = listOf(Position(3440, 9887))),

    // Trollweiss Mountain and the troll caves under it (Troll Romance).
    TROLL_ROMANCE_CAVE_IN(id = 5007, landing = tile(2803, 10187)),
    TROLL_ROMANCE_CAVE_OUT(id = 5011, landing = tile(2822, 3744)),
    TROLL_ROMANCE_TUNNEL_IN(id = 5009, landing = tile(2772, 10231)),
    TROLL_ROMANCE_CREVASSE(id = 5025, landing = tile(2778, 3869)),

    // Feldip Hills, Rantz's cave (Big Chompy Bird Hunting).
    RANTZ_CAVE_IN(id = 3379, landing = tile(2647, 9379),
                  message = "You walk through the cave entrance into a dimly lit cave."),
    RANTZ_CAVE_OUT(id = 3380, landing = tile(2630, 2997),
                   message = "You walk back out of the darkness of the cave into daylight."),
    RANTZ_CAVE_OUT_2(id = 3381, landing = tile(2630, 2997),
                     message = "You walk back out of the darkness of the cave into daylight."),

    // The goblin cave north of Hemenster (Dwarf Cannon).
    DWARF_CANNON_CAVE_IN(id = 2, landing = tile(2620, 9797), delay = 2, arrival = "You cautiously enter the cave."),
    DWARF_CANNON_CAVE_OUT(id = 13, landing = tile(2623, 3391), delay = 1, animation = 828),

    // The public Underground Pass entrance, west of West Ardougne.
    UNDERGROUND_PASS_IN(id = 3213, landing = tile(2494, 9716), message = "You cautiously enter the cave...", delay = 4),
    UNDERGROUND_PASS_OUT(id = 3214, landing = tile(2436, 3315), message = "You leave the underground pass.",
                         delay = 4),

    // The troll pass caves under Trollheim.
    TROLLHEIM_CAVE_SOUTH_IN(id = 3757, landing = tile(2907, 10019), position = Position(2903, 3644)),
    TROLLHEIM_CAVE_NORTH_IN(id = 3757, landing = tile(2907, 10035), position = Position(2907, 3652)),
    TROLLHEIM_CAVE_SOUTH_OUT(id = 3758, landing = tile(2904, 3643), position = Position(2906, 10017)),
    TROLLHEIM_CAVE_NORTH_OUT(id = 3758, landing = tile(2908, 3654), position = Position(2906, 10036),
                            useFrom = listOf(Position(2907, 10035))),

    // Mad Eadgar's cave on top of Trollheim.
    // TODO Once Troll Stronghold is added, players who haven't freed Eadgar go to the copy of the cave without him,
    //  on the ground floor.
    EADGARS_CAVE_IN(id = 3759, landing = tile(2893, 10074, 2)),
    EADGARS_CAVE_OUT(id = 3760, landing = tile(2893, 3671)),

    // The Troll Stronghold.
    STRONGHOLD_IN(id = 3771, landing = tile(2837, 10090, 2)),
    // The exit doors are on blocked wall tiles. They can be used from the corridor immediately west of each door.
    STRONGHOLD_OUT(id = 3772, landing = tile(2840, 3690), useFrom = listOf(Position(2837, 10091, 2))),
    STRONGHOLD_OUT_2(id = 3773, landing = tile(2840, 3690), useFrom = listOf(Position(2837, 10089, 2))),
    STRONGHOLD_OUT_3(id = 3774, landing = tile(2840, 3690), useFrom = listOf(Position(2837, 10090, 2))),

    // The ice troll cave on the Ice Path (Desert Treasure).
    ICE_PATH_CAVE_IN(id = 6440, landing = tile(2874, 3720)),
    ICE_PATH_CAVE_OUT(id = 6447, landing = tile(2867, 3719)),

    // Saba's cave, on the way up Death Plateau.
    SABAS_CAVE_IN(id = 3735, landing = tile(2269, 4752), arriveDelay = true),
    SABAS_CAVE_OUT(id = 3736, landing = tile(2858, 3577), arriveDelay = true),

    // The Kendal's cave on Rellekka's mountain (Mountain Daughter).
    // TODO Once Mountain Daughter is added, players who haven't learnt about the Kendal can't stand the smell ("What a
    //  terrible stench! No one can live there, so you decide not to go either."), and once the corpse is taken back
    //  they don't want to ("You really don't want to go back in there again, now that you don't need to.").
    KENDAL_CAVE_IN(id = 5857, landing = tile(2807, 10105), message = "You take a very deep breath..."),
    KENDAL_CAVE_OUT(id = 5858, landing = tile(2808, 3703), message = "You welcome the fresh air."),

    // Mort Myre, the druids' grotto (Nature Spirit).
    GROTTO_IN(id = 3516, landing = tile(3442, 9734, 1), message = "You prepare to enter the Druid's grotto.",
              arrival = "You see a beautifully tended small grotto area."),
    GROTTO_OUT(id = 3525, landing = tile(3440, 3337), message = "You prepare to exit the Druid's grotto.", delay = 1,
               arrival = "You crawl back out of the grotto."),
    GROTTO_OUT_2(id = 3526, landing = tile(3440, 3337), message = "You prepare to exit the Druid's grotto.", delay = 1,
                 arrival = "You crawl back out of the grotto."),

    // The Hollows under Canifis, between the Myreque's hideout and the cave tunnels (In Search of the Myreque).
    HOLLOWS_TUNNEL_1(id = 5046, landing = tile(3477, 9799), arriveDelay = true, position = Position(3492, 9808)),
    HOLLOWS_TUNNEL_2(id = 5046, landing = tile(3492, 9809), arriveDelay = true, position = Position(3478, 9799)),
    HOLLOWS_TUNNEL_3(id = 5046, landing = tile(3475, 9806), arriveDelay = true, position = Position(3488, 9814)),
    HOLLOWS_TUNNEL_4(id = 5046, landing = tile(3488, 9815), arriveDelay = true, position = Position(3476, 9806)),
    HOLLOWS_TUNNEL_5(id = 5046, landing = tile(3466, 9820), arriveDelay = true, position = Position(3480, 9824)),
    HOLLOWS_TUNNEL_6(id = 5046, landing = tile(3481, 9824), arriveDelay = true, position = Position(3467, 9820)),
    MYREQUE_HIDEOUT_OUT(id = 5046, landing = tile(3491, 9824), arriveDelay = true, position = Position(3505, 9831)),
    MYREQUE_HIDEOUT_COPY_OUT(id = 5046, landing = tile(3491, 9824), arriveDelay = true,
                             position = Position(3505, 9831, 3)),

    // Ivandis's tomb in the Hollows (In Aid of the Myreque).
    // TODO Once In Aid of the Myreque is added, boards cover the entrance until they're smashed with a hammer.
    IVANDIS_TOMB_IN(id = 12770, landing = tile(3461, 9821, 2)),
    IVANDIS_TOMB_OUT(id = 12771, landing = tile(3483, 9832)),

    // The Genie's cave under the Nardah crevice, and the River Elid cave (Spirits of the Elid).
    ELID_CREVICE_UP(id = 10434, landing = tile(3375, 2904), delay = 1, animation = 828),
    ELID_CAVE_OUT(id = 10417, landing = tile(3371, 3129)),

    // Mort'ton, out of the Shade catacombs.
    SHADE_CATACOMBS_OUT(id = 4106, landing = tile(3485, 3322), delay = 1,
                        arrival = "You make your way back out of the Shade tombs.", arriveDelay = true,
                        position = Position(3493, 9726), useFrom = listOf(Position(3493, 9726))),

    // Fenkenstrain's experiment cave, the gate in the passage to the mausoleum (Creature of Fenkenstrain).
    FENKENSTRAIN_CAVE_GATE(id = 5170, landing = across(3510, 3511)),

    // Jaldraocht Pyramid's doors (Desert Treasure).
    JALDRAOCHT_PYRAMID_DOOR(id = 6545, landing = acrossNorth(2898, 2900)),
    JALDRAOCHT_PYRAMID_DOOR_2(id = 6547, landing = acrossNorth(2898, 2900)),

    // Jaldraocht Pyramid, the tunnel down to the altar.
    JALDRAOCHT_PYRAMID_TUNNEL(id = 6481, landing = tile(3233, 9313)),
    JALDRAOCHT_PYRAMID_PORTAL(id = 6551, landing = tile(3233, 2887), position = Position(3233, 9312),
                             useFrom = listOf(Position(3233, 9313))),

    // Out of the rift under Mort Myre (A Soul's Bane).
    TOLNAS_RIFT_OUT(id = 13999, landing = tile(3312, 3450), delay = 1, animation = 828),

    // The Haunted Mine's cart tunnels.
    // TODO Once Haunted Mine is added, crawling in moves the quest on, and a glowing fungus carried out crumbles to
    //  dust ("As you crawl out into the sunlight, the strange fungus you are carrying crumbles to dust.").
    HAUNTED_MINE_TUNNEL_1_IN(id = 4913, landing = tile(3436, 9637), delay = 1, animation = 844, arriveDelay = true),
    HAUNTED_MINE_TUNNEL_1_OUT(id = 4920, landing = tile(3441, 3232), delay = 1, animation = 844, arriveDelay = true),
    HAUNTED_MINE_TUNNEL_2_IN(id = 4914, landing = tile(3405, 9631), delay = 1, animation = 844, arriveDelay = true),
    HAUNTED_MINE_TUNNEL_2_OUT(id = 4921, landing = tile(3429, 3233), delay = 1, animation = 844, arriveDelay = true),
    HAUNTED_MINE_TUNNEL_3_IN(id = 4915, landing = tile(3409, 9623), delay = 1, animation = 844, arriveDelay = true),
    HAUNTED_MINE_TUNNEL_3_OUT(id = 4922, landing = tile(3428, 3225), delay = 1, animation = 844, arriveDelay = true),

    // The Ruins of Uzer's portal room (The Golem).
    // TODO Once The Golem is added, the door can't be opened ("You can't find any way to open the door.") until the
    //  golem has been told about the demon.
    UZER_PORTAL_IN(id = 6310, landing = tile(2720, 4884, 2), delay = 1, arrival = "You step into the portal.",
                   arriveDelay = true),
    UZER_PORTAL_OUT(id = 6282, landing = tile(2713, 4913), delay = 1, arrival = "You step into the portal.",
                    arriveDelay = true),

    // The well between Iban's temple and the Tirannwn temple, and the cave into it (Regicide).
    // TODO Once Regicide is added, the wells only work once the quest has been started.
    REGICIDE_WELL_DOWN(id = 4004, landing = tile(2343, 9622), delay = 1, arrival = "You climb into the well.",
                       animation = 828),
    REGICIDE_WELL_UP(id = 4005, landing = tile(2010, 4712, 1), delay = 1, arrival = "You climb into the well.",
                     animation = 828),
    REGICIDE_CAVE_IN(id = 4006, landing = tile(2314, 9624)),
    REGICIDE_CAVE_OUT(id = 4007, landing = tile(2312, 3216)),

    // The skull doors between the staff-recharging well and the raised main Underground Pass cavern.
    // Story offerings are recorded by the crossing handler. Both directions are public travel.
    UNDERGROUND_PASS_SKULL_DOOR_LEFT(id = 3220, landing = EntranceLanding { from ->
        if (from.y < 6400) Position(2370, 9719) else Position(2173, 4725, 1)
    }),
    UNDERGROUND_PASS_SKULL_DOOR_RIGHT(id = 3221, landing = UNDERGROUND_PASS_SKULL_DOOR_LEFT.landing),

    // Repeat visits use Regicide's separate temple copy. Its native door models match the main cavern temple
    // at offset (+128, -64); reconstruct the door transition without spawning Iban or advancing either quest.
    // The quest handler selects the original encounter when the doll and disguise are ready.
    UNDERGROUND_PASS_TEMPLE_RIGHT(id = 3333, landing = EntranceLanding { from ->
        if (from.x < 2050) Position(2145, 4648, 1) else Position(2013, 4712, 1)
    }, useFrom = listOf(Position(2014, 4712, 1), Position(2145, 4648, 1))),
    UNDERGROUND_PASS_TEMPLE_LEFT(id = 3334, landing = EntranceLanding { from ->
        if (from.x < 2050) Position(2145, 4647, 1) else Position(2013, 4711, 1)
    }, useFrom = listOf(Position(2014, 4711, 1), Position(2145, 4647, 1))),

    // Baxtorian Falls, out of the Waterfall Dungeon.
    WATERFALL_DUNGEON_OUT(id = 2000, landing = tile(2511, 3463), message = "You exit the dungeon."),

    // The Dig Site, the ropes back up the shafts.
    DIG_SITE_ROPE_WEST(id = 2352, landing = tile(3370, 3427), animation = 832, face = Direction.SOUTH),
    DIG_SITE_ROPE_EAST(id = 2353, landing = tile(3354, 3417), animation = 832, face = Direction.WEST),

    // West Ardougne, the mud pile out of the sewer (Plague City).
    PLAGUE_CITY_MUD_PILE(id = 2533, landing = tile(2566, 3331), delay = 1, arrival = "You climb up the mud pile.",
                         animation = 828),
    PLAGUE_CITY_PIPE(id = 2542, landing = tile(2529, 3304), delay = 1, message = "You climb through the sewer pipe.",
                     position = Position(2514, 9737)),

    // Enakhra's temple: the secret entrances down from the desert, the sand piles back up, and the stone ladders
    // between its floors.
    // TODO Once Enakhra's Lament is added, each entrance stays covered by a boulder until it's been climbed out of.
    ENAKHRAS_TEMPLE_NORTH_IN(id = 11045, landing = tile(3086, 9333, 1), delay = 1, animation = 827),
    ENAKHRAS_TEMPLE_EAST_IN(id = 11046, landing = tile(3124, 9328, 1), delay = 1, animation = 827),
    ENAKHRAS_TEMPLE_SOUTH_IN(id = 11047, landing = tile(3120, 9288, 1), delay = 1, animation = 827),
    ENAKHRAS_TEMPLE_WEST_IN(id = 11048, landing = tile(3080, 9306, 1), delay = 1, animation = 827),
    ENAKHRAS_TEMPLE_NORTH_OUT(id = 10950, landing = near(3148, 2936), delay = 1, animation = 828,
                              position = Position(3087, 9333, 1)),
    ENAKHRAS_TEMPLE_EAST_OUT(id = 10950, landing = near(3194, 2924), delay = 1, animation = 828,
                             position = Position(3124, 9329, 1)),
    ENAKHRAS_TEMPLE_SOUTH_OUT(id = 10950, landing = near(3189, 2887), delay = 1, animation = 828,
                              position = Position(3120, 9289, 1)),
    ENAKHRAS_TEMPLE_WEST_OUT(id = 10950, landing = near(3146, 2907), delay = 1, animation = 828,
                             position = Position(3081, 9306, 1)),
    ENAKHRAS_TEMPLE_NORTH_LADDER_UP(id = 11043, landing = row(9301, 2), delay = 1, animation = 828,
                                    position = Position(3104, 9300, 1)),
    ENAKHRAS_TEMPLE_NORTH_LADDER_UP_2(id = 11043, landing = row(9301, 2), delay = 1, animation = 828,
                                      position = Position(3105, 9300, 1)),
    ENAKHRAS_TEMPLE_NORTH_LADDER_DOWN(id = 11044, landing = row(9299, 1), delay = 1, animation = 827,
                                      position = Position(3104, 9300, 2)),
    ENAKHRAS_TEMPLE_NORTH_LADDER_DOWN_2(id = 11044, landing = row(9299, 1), delay = 1, animation = 827,
                                        position = Position(3105, 9300, 2)),
    ENAKHRAS_TEMPLE_SOUTH_LADDER_UP(id = 11043, landing = row(9284, 2), delay = 1, animation = 828,
                                    position = Position(3104, 9285, 1)),
    ENAKHRAS_TEMPLE_SOUTH_LADDER_UP_2(id = 11043, landing = row(9284, 2), delay = 1, animation = 828,
                                      position = Position(3105, 9285, 1)),
    ENAKHRAS_TEMPLE_SOUTH_LADDER_DOWN(id = 11044, landing = row(9286, 1), delay = 1, animation = 827,
                                      position = Position(3104, 9285, 2)),
    ENAKHRAS_TEMPLE_SOUTH_LADDER_DOWN_2(id = 11044, landing = row(9286, 1), delay = 1, animation = 827,
                                        position = Position(3105, 9285, 2)),

    // Karamja, the rope up out of the Viyeldi caves to the shaman caves (Legends' Quest).
    VIYELDI_CAVES_UP(id = 2958, landing = tile(2760, 9328),
                     message = "You climb back up the rope to the Shaman Caves..", delay = 2, animation = 828),

    // Sophanem, the hole out through the east wall and the rock back in (Icthlarin's Little Helper).
    // TODO Once Icthlarin's Little Helper is added, the rock only opens once the Wanderer has hypnotised the player.
    SOPHANEM_HOLE(id = 6620, landing = tile(3321, 2858), useFrom = listOf(Position(3320, 2796))),
    SOPHANEM_ROCK(id = 6621, landing = tile(3319, 2796), delay = 5),

    // The Shadow Dungeon's ladder, which only shows while the ring of visibility is worn (Desert Treasure).
    SHADOW_DUNGEON_DOWN(id = 6560, landing = tile(2630, 5071), delay = 1, animation = 827),

    // The lighthouse, down to its basement and the dagannoth cave below (Horror from the Deep).
    // TODO Once Horror from the Deep is added, the door needs Jossik's key the first time ("You unlock the Lighthouse
    //  front door."), players who haven't finished the quest go into its copy of the lighthouse, and the iron ladder
    //  down only works once the light is fixed.
    LIGHTHOUSE_DOOR(id = 4577, landing = acrossNorth(3635, 3636), position = Position(2509, 3636),
                    useFrom = listOf(Position(2509, 3635), Position(2509, 3636))),
    LIGHTHOUSE_QUEST_COPY_DOOR(id = 4577, landing = tile(2509, 3635), position = Position(2445, 4596)),
    LIGHTHOUSE_BASEMENT_DOWN(id = 4383, landing = tile(2518, 9994, 1), delay = 1, animation = 827,
                             position = Position(2509, 3644)),
    LIGHTHOUSE_BASEMENT_UP(id = 4412, landing = tile(2510, 3644), delay = 1, animation = 828,
                           position = Position(2519, 9994, 1)),
    LIGHTHOUSE_CAVE_DOWN(id = 4485, landing = tile(2515, 10008), delay = 1, animation = 827,
                         position = Position(2515, 10006, 1)),
    LIGHTHOUSE_CAVE_UP(id = 4413, landing = tile(2515, 10005, 1), delay = 1, animation = 828,
                       position = Position(2515, 10007)),

    // Paterdomus, the trapdoor under the temple down to the library (In Aid of the Myreque).
    // TODO Once In Aid of the Myreque is added, the trapdoor only shows once it's been unlocked with the library key.
    PATERDOMUS_LIBRARY_DOWN(id = 12762, landing = near(3413, 9868, 2), delay = 1, animation = 827),

    // The Temple of Light's tunnel to the dwarves' camp under the Underground Pass, and the stairs back down
    // (Mourning's End Part II).
    TEMPLE_OF_LIGHT_TUNNEL(id = 9977, landing = tile(2311, 9793), delay = 4),
    TEMPLE_OF_LIGHT_STAIRS(id = 9974, landing = tile(1857, 4639), delay = 4),

    // The Mogre camp's underwater cavern (Recipe for Disaster).
    // TODO Once Recipe for Disaster is added, Nung has to have asked for help first ("You have no idea what is in
    //  there, best leave it for the time being."), and swimmers need 5 rocks to sink in ("You won't be able to fight
    //  in there while swimming." "You need to collect 5 rocks to get into the cave.").
    MOGRE_CAVERN_IN(id = 12460, landing = row(9520, 1), message = "You enter the cave..."),
    MOGRE_CAVERN_IN_2(id = 12461, landing = row(9520, 1), message = "You enter the cave..."),
    MOGRE_CAVERN_OUT(id = 12462, landing = row(9515, 1), message = "You exit the cave...",
                     arrival = "You kick off the sea bed and begin swimming again."),
    MOGRE_CAVERN_OUT_2(id = 12463, landing = row(9515, 1), message = "You exit the cave...",
                       arrival = "You kick off the sea bed and begin swimming again."),

    // The caves of Recipe for Disaster's King Awowogei part: back up from the tch'ki nut cave and the snake pit, and in
    // and out of the stuffed-snake cave under the Temple of Marimbo.
    TCHIKI_NUT_CAVE_UP(id = 12616, landing = near(2758, 2730), delay = 1, animation = 828),
    SNAKE_PIT_UP(id = 12601, landing = near(2921, 2723), delay = 1, animation = 828),
    STUFFED_SNAKE_CAVE_IN(id = 12617, landing = tile(3068, 5485)),
    STUFFED_SNAKE_CAVE_OUT(id = 12657, landing = tile(2804, 9199)),

    // Ape Atoll: the bamboo ladder into the dungeon under it, and the ropes back up to the trapdoors (Monkey Madness).
    APE_ATOLL_DUNGEON_DOWN(id = 4780, landing = shift(0, 6400), delay = 3, arrival = "You climb down the ladder.",
                           animation = 827),
    APE_ATOLL_DUNGEON_UP(id = 4781, landing = shift(0, -6400), delay = 3, arrival = "You climb up the ladder.",
                         animation = 828),
    APE_ATOLL_EAST_WAREHOUSE_UP(id = 4728, landing = near(2764, 2769), delay = 3, arrival = "You climb up the rope.",
                                animation = 828),
    APE_ATOLL_WEST_WAREHOUSE_UP(id = 4889, landing = near(2749, 2768), delay = 3, arrival = "You climb up the rope.",
                                animation = 828),
    APE_ATOLL_TEMPLE_UP(id = 4881, landing = near(2807, 2785), message = "You climb up the rope.", delay = 3,
                        animation = 828),

    // The wall cracks between the jungle demon's arena, its corners and Bonzara's room (Monkey Madness).
    MONKEY_MADNESS_CRACK_BONZARA(id = 5793, landing = tile(2715, 9184), message = "You enter the crack in the wall.",
                                 delay = 4),
    MONKEY_MADNESS_CRACK_NW(id = 5794, landing = tile(2696, 9212, 1), message = "You enter the crack in the wall.",
                            delay = 4),
    MONKEY_MADNESS_CRACK_NE(id = 5795, landing = tile(2741, 9205, 1), message = "You enter the crack in the wall.",
                            delay = 4),
    MONKEY_MADNESS_CRACK_SW(id = 5796, landing = tile(2690, 9163, 1), message = "You enter the crack in the wall.",
                            delay = 4),
    MONKEY_MADNESS_CRACK_SE(id = 5797, landing = tile(2736, 9159, 1), message = "You enter the crack in the wall.",
                            delay = 4),
    MONKEY_MADNESS_CRACK_CENTRE(id = 5798, landing = tile(2415, 9908), message = "You enter the crack in the wall.",
                                delay = 4),

    // The Watchtower's skavid caves: the ways out, and the tunnel down into Yanille.
    SKAVID_CAVE_1_OUT(id = 2817, landing = tile(2562, 3024)),
    SKAVID_CAVE_2_OUT(id = 2818, landing = tile(2524, 3070)),
    SKAVID_CAVE_3_OUT(id = 2819, landing = tile(2540, 3054)),
    SKAVID_CAVE_4_OUT(id = 2820, landing = tile(2553, 3054)),
    SKAVID_CAVE_5_OUT(id = 2821, landing = tile(2552, 3034)),
    SKAVID_CAVE_6_OUT(id = 2822, landing = tile(2529, 3013)),
    SKAVID_TUNNEL_TO_YANILLE(id = 2823, landing = tile(2585, 3108), message = "You enter the tunnel.",
                             arrival = "So that's how the skavids are getting into Yanille!"),
    OGRE_ENCLAVE_OUT(id = 2813, landing = tile(2540, 3054)),

    // Below Prifddinas: the Iorwerth Dungeon and the Trahaearn mine.
    IORWERTH_DUNGEON_IN(id = ImportedObjects.number(36690), landing = tile(2201, 9693)),
    IORWERTH_DUNGEON_OUT(id = ImportedObjects.number(36691), landing = tile(2201, 3294)),
    TRAHAEARN_MINE_IN(id = ImportedObjects.number(36556), landing = tile(2278, 9702)),
    TRAHAEARN_MINE_OUT(id = ImportedObjects.number(36215), landing = tile(2247, 3299)),

    // The old ruin near Witchaven, down into the Witchaven Dungeon.
    WITCHAVEN_RUIN_IN(id = ImportedObjects.number(18270), landing = tile(2696, 9683),
                      message = "You climb down into the old ruin."),

    // The platforms between Prifddinas and Zalcano's prison, and those of the lobby of the Gauntlet.
    // TODO Once Song of the Elves is added, only players who have finished it may use them.
    ZALCANO_PRISON_IN(id = ImportedObjects.number(36198), landing = tile(3033, 6068), delay = 1),
    ZALCANO_PRISON_OUT(id = ImportedObjects.number(36197), landing = tile(2259, 3306), delay = 1),
    GAUNTLET_LOBBY_IN(id = ImportedObjects.number(36081), landing = tile(3032, 6125, 1), delay = 1),
    GAUNTLET_LOBBY_OUT(id = ImportedObjects.number(36082), landing = tile(2204, 3364), delay = 1),

    // The arena of the Nightmare, from the pool in the Sisterhood Sanctuary below Slepe.
    NIGHTMARE_ARENA_IN(id = ImportedObjects.number(29706), landing = tile(3872, 9942, 3),
                       message = "You drink from the pool...", delay = 2, arrival = "...and fall into a nightmare.",
                       animation = 829),
    NIGHTMARE_ARENA_OUT(id = ImportedObjects.number(37730), landing = tile(3808, 9778, 1), delay = 1,
                        arrival = "You wake up beside the pool."),

    // The smoky cave south of Castle Wars, into the Smoke Devil Dungeon, and the crevice back out.
    SMOKE_DEVIL_DUNGEON_IN(id = ImportedObjects.number(30176), landing = tile(2404, 9415)),
    SMOKE_DEVIL_DUNGEON_OUT(id = ImportedObjects.number(534), landing = tile(2412, 3060),
                            useFrom = listOf(Position(2404, 9415))),

    // The cave north of Piscatoris, into the Kraken Cove, and the way out.
    KRAKEN_COVE_IN(id = ImportedObjects.number(30177), landing = tile(2276, 9988)),
    KRAKEN_COVE_OUT(id = ImportedObjects.number(30178), landing = tile(2278, 3610),
                    useFrom = listOf(Position(2276, 9988))),

    // The two flights of steps to the upper level of the Rellekka Hunter area.
    HUNTER_WEST_STEPS_UP(id = ImportedObjects.number(19690), landing = near(2715, 3802, 1),
                         position = Position(2715, 3799)),
    HUNTER_WEST_STEPS_DOWN(id = ImportedObjects.number(19691), landing = near(2715, 3798),
                           position = Position(2715, 3800, 1)),
    HUNTER_EAST_STEPS_UP(id = ImportedObjects.number(19690), landing = near(2726, 3805, 1),
                         position = Position(2726, 3802)),
    HUNTER_EAST_STEPS_DOWN(id = ImportedObjects.number(19691), landing = near(2726, 3801),
                           position = Position(2726, 3803, 1)),

    // The ladder between the upper floor of the Troll Stronghold and the roof garden.
    // TODO Once My Arm's Big Adventure is added, only players who have started it can use this ladder.
    TROLL_LADDER_UP(id = ImportedObjects.number(18834), landing = tile(2831, 3676), animation = 828, delay = 1),
    TROLL_LADDER_DOWN(id = ImportedObjects.number(18833), landing = tile(2831, 10076, 2), animation = 827, delay = 1),

    // The Stronghold Slayer Cave, below the Tree Gnome Stronghold, and the two halves of the tunnel back up.
    STRONGHOLD_SLAYER_CAVE_IN(id = ImportedObjects.number(26709), landing = tile(2429, 9824)),
    STRONGHOLD_SLAYER_CAVE_OUT_SOUTH(id = ImportedObjects.number(27257), landing = tile(2430, 3424)),
    STRONGHOLD_SLAYER_CAVE_OUT_NORTH(id = ImportedObjects.number(27258), landing = tile(2430, 3424)),

    // The cave of the ice trolls. The western mouth is the way in, and the openings in the north lead out to the north
    // eastern mouth.
    // TODO Once The Fremennik Isles is added, the north eastern mouth is the way in until the quest is done.
    ICE_TROLL_CAVE_IN(id = ImportedObjects.number(21585), landing = tile(2420, 10279, 1), delay = 1),
    ICE_TROLL_CAVE_LADDER(id = ImportedObjects.number(21592), landing = tile(2319, 3892), animation = 828, delay = 1),
    ICE_TROLL_CAVE_EXIT(id = ImportedObjects.number(21560), landing = tile(2401, 3888), delay = 1),
    ICE_TROLL_CAVE_WEST_OPENING(id = ImportedObjects.number(21597), landing = tile(2401, 3888), delay = 1),
    ICE_TROLL_CAVE_OPENING(id = ImportedObjects.number(21598), landing = tile(2401, 3888), delay = 1),
    ICE_TROLL_CAVE_EAST_OPENING(id = ImportedObjects.number(21599), landing = tile(2401, 3888), delay = 1),

    // The cave north of Darkmeyer to the Morytania spider cave.
    SPIDER_CAVE_IN(id = ImportedObjects.number(42594), landing = tile(3679, 9797)),
    SPIDER_CAVE_OUT(id = ImportedObjects.number(42595), landing = tile(3657, 3407)),
    // The cave mouths that join the passages of the laboratories below Meiyerditch.
    LABORATORY_WEST_EASTWARD(id = ImportedObjects.number(43762), landing = tile(3543, 9772),
        useFrom = listOf(Position(3539, 9772))),
    LABORATORY_WEST_WESTWARD(id = ImportedObjects.number(43763), landing = tile(3539, 9772),
        useFrom = listOf(Position(3543, 9772))),
    LABORATORY_SOUTH_NORTHWARD(id = ImportedObjects.number(43757), landing = tile(3555, 9788),
        useFrom = listOf(Position(3555, 9783))),
    LABORATORY_SOUTH_SOUTHWARD(id = ImportedObjects.number(43758), landing = tile(3555, 9783),
        useFrom = listOf(Position(3555, 9788))),
    LABORATORY_NORTH_SOUTHWARD(id = ImportedObjects.number(43755), landing = tile(3560, 9809),
        useFrom = listOf(Position(3560, 9814))),
    LABORATORY_NORTH_NORTHWARD(id = ImportedObjects.number(43756), landing = tile(3560, 9814),
        useFrom = listOf(Position(3560, 9809))),
    // The web tunnels between the main cavern of the spider cave and its three far chambers.
    WEB_TUNNEL_EAST_IN(id = ImportedObjects.number(54152), landing = tile(3684, 9820), position = Position(3678, 9819)),
    WEB_TUNNEL_EAST_OUT(id = ImportedObjects.number(54155), landing = tile(3677, 9820), position = Position(3681, 9819)),
    WEB_TUNNEL_FAR_IN(id = ImportedObjects.number(54152), landing = tile(3696, 9838), position = Position(3690, 9836)),
    WEB_TUNNEL_FAR_OUT(id = ImportedObjects.number(54155), landing = tile(3689, 9838), position = Position(3693, 9836)),
    WEB_TUNNEL_NORTH_IN(id = ImportedObjects.number(54152), landing = tile(3678, 9849), position = Position(3677, 9843)),
    WEB_TUNNEL_NORTH_OUT(id = ImportedObjects.number(54157), landing = tile(3678, 9842), position = Position(3677, 9846)),

    // The Ancient Cavern: the whirlpool in the Baxtorian Falls, the logs out by the river and the steps to the forge. Old
    // School asks for barbarian training, which Luna lacks.
    ANCIENT_CAVERN_WHIRLPOOL(id = ImportedObjects.number(25274), landing = tile(1768, 5366, 1),
                             message = "You dive into the swirling whirlpool...", delay = 6,
                             animation = ImportedNpcs.animation(6723)),
    ANCIENT_CAVERN_LOG(id = ImportedObjects.number(25216), landing = tile(2531, 3446),
                       message = "You ride the log down the underground river...", delay = 2),
    ANCIENT_CAVERN_STEPS_UP(id = ImportedObjects.number(32212), landing = tile(1744, 5321, 1)),
    ANCIENT_CAVERN_STEPS_DOWN(id = ImportedObjects.number(32211), landing = tile(1746, 5322)),

    // The strange hole to the Sourhog Cave and the rope back, and the two halves of the cave out of the Brine Rat
    // Cavern, which is entered with a spade.
    // TODO Once A Porcine of Interest and Olaf's Quest are added, these need them.
    SOURHOG_CAVE(id = ImportedObjects.number(40308), landing = tile(3158, 9713)),
    SOURHOG_CAVE_ROPE(id = ImportedObjects.number(40330), landing = tile(3150, 3349)),
    BRINE_RAT_CAVE_NORTH(id = ImportedObjects.number(23157), landing = tile(2729, 3734)),
    BRINE_RAT_CAVE_SOUTH(id = ImportedObjects.number(23158), landing = tile(2729, 3734)),

    // The Ruins of Camdozaal below Ice Mountain.
    CAMDOZAAL_IN(id = ImportedObjects.number(41439), landing = tile(2952, 5762)),
    CAMDOZAAL_OUT(id = ImportedObjects.number(41446), landing = tile(2998, 3494));

    companion object {

        /**
         * The entrances by object id.
         */
        val BY_ID = values().groupBy { it.id }

        /**
         * Returns the entrance for the object [id] on [position], or `null` if there isn't one.
         */
        fun forObject(id: Int, position: Position) =
            BY_ID[id]?.let { list ->
                list.firstOrNull { it.position == position } ?: list.firstOrNull { it.position == null }
            }
    }
}
