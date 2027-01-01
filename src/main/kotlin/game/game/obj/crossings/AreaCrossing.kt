package game.obj.crossings

import api.predef.*
import api.predef.ext.*
import game.skill.agility.AgilityApproach
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.game.model.`object`.GameObject
import kotlin.math.abs

/**
 * The gates, barriers and other ways through the imported areas that are not doors, ladders or stairs. A click on one
 * takes the player from the end they stand nearer to the other end of the same lane.
 *
 * The rules follow Old School RuneScape, without the quests that Luna does not have, see [CrossingRule].
 *
 * @param objects The Old School numbers of the objects that are clicked, see [ImportedObjects].
 * @param lanes The ways through, from outside to inside.
 * @param rule What it asks of the player.
 * @param move How the player gets across.
 * @param xp The Agility experience for crossing.
 * @param distance How near an object a player must come, in tiles, before a click on it counts. Many are across a gap,
 * or on tiles that nobody can stand beside.
 * @param option The menu option that crosses, from 1.
 * @author cbartram
 */
internal enum class AreaCrossing(private val objects: Set<Int>,
                                 val lanes: List<Lane>,
                                 val rule: CrossingRule = CrossingRule.FREE,
                                 val move: CrossingMove = CrossingMove.WALK,
                                 val xp: Double = 0.0,
                                 distance: Int = 3,
                                 val option: Int = 1) {

    // TODO Once Song of the Elves is added, only players who have finished it may enter Prifddinas.
    PRIFDDINAS_GATES(setOf(36522, 36523),
                     (2238..2241).map { Lane(Position(it, 3269), Position(it, 3272)) } +
                         (2238..2241).map { Lane(Position(it, 3386), Position(it, 3383)) } +
                         (3326..3329).map { Lane(Position(2181, it), Position(2184, it)) } +
                         (3326..3329).map { Lane(Position(2298, it), Position(2295, it)) }),

    // The entrance of the Warriors' Guild and the door at its back.
    WARRIORS_GUILD_DOORS(setOf(24318),
                         listOf(Lane(Position(2877, 3546), Position(2876, 3546)),
                                Lane(Position(2837, 3549), Position(2838, 3549))),
                         CrossingRule.WARRIORS_GUILD, distance = 1),

    // The doors of the two cyclops rooms, on its top floor and in its basement. They ask for no tokens.
    WARRIORS_GUILD_CYCLOPES(setOf(24306, 24309),
                            (3540..3541).map { Lane(Position(2846, it, 2), Position(2847, it, 2)) }, distance = 1),
    WARRIORS_GUILD_BASEMENT(setOf(10043), listOf(Lane(Position(2911, 9968), Position(2912, 9968))), distance = 1),

    // The two shortcuts of the Iorwerth Dungeon.
    IORWERTH_WEST_GAP(setOf(36692, 36693), listOf(Lane(Position(2198, 9689), Position(2192, 9689))),
                      CrossingRule.agility(78), CrossingMove.SQUEEZE),
    IORWERTH_SOUTH_GAP(setOf(36694, 36695), listOf(Lane(Position(2218, 9668), Position(2208, 9668))),
                       CrossingRule.agility(84), CrossingMove.SQUEEZE),
    // The blockage of the Sourhog Cave and the picture wall of the Brine Rat Cavern.
    // TODO Once Olaf's Quest is added, the picture wall needs its puzzle.
    SOURHOG_BLOCKAGE(setOf(40331), (3156..3157).map { Lane(Position(it, 9705), Position(it, 9703)) },
                     move = CrossingMove.RUBBLE),
    BRINE_RAT_PICTURE_WALL(setOf(23156), listOf(Lane(Position(2707, 10147), Position(2706, 10147))),
                           move = CrossingMove.BARRIER),

    ZALCANO_BARRIER(setOf(36201), (3033..3034).map { Lane(Position(it, 6063), Position(it, 6061)) }),

    // TODO Once Sins of the Father is added, these need the quest, and the castle gates the one after it.
    CASTLE_DRAKAN_GATES(setOf(29613, 39313), (3357..3359).map { Lane(Position(3591, it), Position(3588, it)) }),
    DARKMEYER_CRACKED_WALL(setOf(39170), listOf(Lane(Position(3627, 3328), Position(3627, 3332))),
                           move = CrossingMove.CRAWL),

    // TODO Once Beneath Cursed Sands is added, Menaphos and the way to the Necropolis need it.
    MENAPHOS_GATES(setOf(44049, 20341), (2784..2785).map { Lane(Position(3184, it), Position(3186, it)) } +
        (3243..3244).map { Lane(Position(it, 2812), Position(it, 2810)) } +
        (2784..2785).map { Lane(Position(3264, it), Position(3266, it)) }),
    NECROPOLIS_RUBBLE(setOf(44003), listOf(Lane(Position(3347, 2759), Position(3349, 2759))),
                      move = CrossingMove.RUBBLE),

    // A stone leads south to a patch of shore, and two more lead west from there to the island with the fairy ring.
    NECROPOLIS_ISLAND_STONES(setOf(43989), listOf(Lane(Position(3295, 2700), Position(3289, 2700))),
                             CrossingRule.agilityToEnter(62), CrossingMove.STONES),
    NECROPOLIS_STONE(setOf(43990), listOf(Lane(Position(3295, 2708), Position(3295, 2704))),
                     CrossingRule.agilityToEnter(62), CrossingMove.STONES),

    UNKAH_PASSES(setOf(41326), (3167..3168).map { Lane(Position(it, 2819), Position(it, 2816)) } +
        (2842..2843).map { Lane(Position(3193, it), Position(3196, it)) }, CrossingRule.SHANTAY_PASS),

    // TODO Once Dragon Slayer II is added, only players who have finished it may enter the guild.
    MYTHS_GUILD_BARRIER(setOf(31616), (2456..2458).map { Lane(Position(it, 2862), Position(it, 2860)) }),

    // TODO Once Ghosts Ahoy is added, players who have not finished it pay two ecto-tokens to enter, here and at the two
    //  barriers of PortPhasmatysBarrier.
    PORT_PHASMATYS_SOUTH_BARRIER(setOf(57723),
                                 (3669..3670).map { Lane(Position(it, 3452), Position(it, 3454)) }, option = 4),

    // The barriers on the bridge between the ogresses and the basement of the Myths' Guild, which is open to all, and
    // the pillar over the chasm to the northern caves.
    CORSAIR_DUNGEON_BARRIERS(setOf(31617), (8986..8987).map { Lane(Position(1969, it, 1), Position(1967, it, 1)) },
                             move = CrossingMove.BARRIER),
    CORSAIR_DUNGEON_PILLAR(setOf(31809), listOf(Lane(Position(1981, 8994, 1), Position(1981, 8999, 1))),
                           CrossingRule.CORSAIR_PILLAR, CrossingMove.JUMP, 1.5),

    CORSAIR_COVE_ROCKS(setOf(31757), listOf(Lane(Position(2546, 2873), Position(2546, 2871))),
                       CrossingRule.agilityToEnter(10), CrossingMove.ROCKS, 1.0),
    RESOURCE_AREA_ROCKS(setOf(31758, 31759), listOf(Lane(Position(2489, 2898), Position(2485, 2898))),
                        CrossingRule.RESOURCE_AREA, CrossingMove.ROCKS, 2.0),

    GANGPLANKS(setOf(31756, 34948, 34949),
               listOf(Lane(Position(2578, 2840), Position(2578, 2837, 1)),
                      Lane(Position(2589, 2851), Position(2592, 2851, 1)),
                      Lane(Position(2157, 3330), Position(2157, 3333, 1))),
               move = CrossingMove.BOARD),

    // Meiyerditch, from the boat over the city wall and through the houses.
    // TODO Once Darkness of Hallowvale is added, its loose walls, table, ladder and floor start out closed.
    MEIYERDITCH_SHORE(setOf(17958, 17959, 17960), listOf(Lane(Position(3605, 3161, 1), Position(3601, 3163, 1))),
                      move = CrossingMove.ROCKS),
    MEIYERDITCH_WALL_HOLE(setOf(18034, 18036), listOf(Lane(Position(3590, 3173, 1), Position(3588, 3173))),
                          move = CrossingMove.CLIMB),
    MEIYERDITCH_RUBBLE(setOf(18037, 18038), listOf(Lane(Position(3588, 3180), Position(3592, 3180))),
                       move = CrossingMove.RUBBLE),
    MEIYERDITCH_FLOORBOARDS(setOf(18070, 18071, 18072, 18073, 18089, 18090, 18093, 18094, 18097, 18098, 18109, 18110,
                                  18111, 18112, 18113, 18114, 18117, 18118),
                            listOf(Lane(Position(3598, 3203, 1), Position(3598, 3201, 1)),
                                   Lane(Position(3599, 3200, 1), Position(3601, 3200, 1)),
                                   Lane(Position(3598, 3222, 1), Position(3601, 3222, 1)),
                                   Lane(Position(3615, 3218, 1), Position(3615, 3216, 1)),
                                   Lane(Position(3613, 3208, 3), Position(3613, 3205, 3)),
                                   Lane(Position(3623, 3223, 1), Position(3623, 3226, 1)),
                                   Lane(Position(3622, 3230, 1), Position(3622, 3232, 1)),
                                   Lane(Position(3624, 3240, 1), Position(3626, 3240, 1)),
                                   Lane(Position(3633, 3256, 1), Position(3636, 3256, 1))),
                            CrossingRule.MEIYERDITCH, CrossingMove.JUMP),
    MEIYERDITCH_FALLEN_WALLS(setOf(18076, 18077, 18081, 18082, 18103, 18104),
                             listOf(Lane(Position(3605, 3203, 1), Position(3605, 3206, 1)),
                                    Lane(Position(3601, 3214, 1), Position(3604, 3214, 1)),
                                    Lane(Position(3623, 3207, 1), Position(3623, 3210, 1))),
                             CrossingRule.MEIYERDITCH),
    MEIYERDITCH_CRAWL(setOf(18078, 18088), listOf(Lane(Position(3606, 3207, 1), Position(3606, 3208, 1)),
                                                 Lane(Position(3596, 3223, 1), Position(3597, 3223, 1))),
                      CrossingRule.MEIYERDITCH, CrossingMove.CRAWL),
    MEIYERDITCH_TUNNEL(setOf(18061, 18085), listOf(Lane(Position(3598, 3215), Position(3598, 3220))),
                       CrossingRule.MEIYERDITCH, CrossingMove.CRAWL),
    MEIYERDITCH_SHELVES(setOf(18086, 18087, 18095, 18096, 18105, 18106, 18107, 18108),
                        listOf(Lane(Position(3594, 3223), Position(3593, 3223, 1)),
                               Lane(Position(3615, 3210, 1), Position(3614, 3210, 2)),
                               Lane(Position(3623, 3217, 1), Position(3623, 3218, 2)),
                               Lane(Position(3626, 3221, 1), Position(3625, 3221, 2))),
                        CrossingRule.MEIYERDITCH, CrossingMove.CLIMB),
    MEIYERDITCH_WASHING_LINE(setOf(18099, 18100), listOf(Lane(Position(3616, 3202, 2), Position(3622, 3202, 2))),
                             CrossingRule.MEIYERDITCH, CrossingMove.BALANCE),
    MEIYERDITCH_HIDDEN_DOOR(setOf(17980), listOf(Lane(Position(3640, 3253), Position(3640, 3252)))),
    MEIYERDITCH_CITY_WALL(setOf(39172, 39173), listOf(Lane(Position(3595, 3310, 1), Position(3595, 3312))),
                          move = CrossingMove.CLIMB),
    FEROX_BARRIERS(setOf(39652, 39653),
                   (3628..3629).map { Lane(Position(3122, it), Position(3123, it)) } +
                       (3134..3135).map { Lane(Position(it, 3640), Position(it, 3639)) } +
                       (3134..3135).map { Lane(Position(it, 3616), Position(it, 3617)) } +
                       (3634..3635).map { Lane(Position(3155, it), Position(3154, it)) },
                   CrossingRule.FEROX_BARRIER, CrossingMove.BARRIER),

    // The two ways from the top of Trollheim to the hole of the God Wars Dungeon.
    // TODO Once Troll Stronghold is added, both need Dad to be defeated.
    GOD_WARS_BOULDER(setOf(26415), (2898..2899).map { Lane(Position(it, 3715), Position(it, 3719)) },
                     CrossingRule.GOD_WARS_BOULDER, CrossingMove.CRAWL),
    GOD_WARS_CRACK(setOf(26382), listOf(Lane(Position(2899, 3713), Position(2904, 3720))),
                   CrossingRule.agilityToEnter(60), CrossingMove.CRAWL),

    // The way from the shore off Weiss up the cliff into the village, and the boulder before the herb patch. Each is
    // its own entry, because one ends where the next begins.
    // TODO Once Making Friends with My Arm is added, the way up needs the quest and its Agility level.
    WEISS_SHORE_ROCKSLIDE(setOf(33184), listOf(Lane(Position(2852, 3966), Position(2852, 3964))),
                          move = CrossingMove.ROCKS),
    WEISS_ROCKSLIDE(setOf(33185), listOf(Lane(Position(2852, 3964), Position(2855, 3964))), move = CrossingMove.ROCKS),
    WEISS_ROPE(setOf(33187, 33188), listOf(Lane(Position(2855, 3964), Position(2853, 3961))),
               move = CrossingMove.CLIMB),
    WEISS_LEDGE(setOf(33190), listOf(Lane(Position(2853, 3961), Position(2857, 3961))), move = CrossingMove.BALANCE),
    WEISS_TOP_ROCKSLIDE(setOf(33191), listOf(Lane(Position(2859, 3962), Position(2859, 3960))),
                        move = CrossingMove.ROCKS),
    WEISS_FALLEN_TREE(setOf(33192), listOf(Lane(Position(2857, 3957), Position(2857, 3954))),
                      move = CrossingMove.CRAWL),
    WEISS_FENCE(setOf(33219), listOf(Lane(Position(2890, 3949), Position(2890, 3948))), move = CrossingMove.SQUEEZE),
    WEISS_LITTLE_BOULDER(setOf(33312), listOf(Lane(Position(2850, 3936), Position(2852, 3936))),
                         move = CrossingMove.ROCKS),

    // The rope bridges from Neitiznot to the snowy strip north of it, and from there to the islands of the ice trolls.
    NEITIZNOT_WEST_BRIDGE(setOf(21306, 21307), listOf(Lane(Position(2317, 3823), Position(2317, 3832)))),
    NEITIZNOT_EAST_BRIDGE(setOf(21308, 21309), listOf(Lane(Position(2343, 3820), Position(2343, 3829)))),
    ICE_TROLL_WEST_BRIDGE(setOf(21310, 21311), listOf(Lane(Position(2314, 3839), Position(2314, 3848)))),
    ICE_TROLL_EAST_BRIDGE(setOf(21312, 21313), listOf(Lane(Position(2355, 3839), Position(2355, 3848)))),

    // The frayed rope bridge to the island with the runite rock. Its ends are solid, so nobody walks past the rule.
    RUNITE_BRIDGE(setOf(21314, 21315), listOf(Lane(Position(2378, 3839), Position(2378, 3848))),
                  CrossingRule.agilityToEnter(40)),

    // The rope bridges in the cave of the ice trolls.
    ICE_TROLL_CAVE_EAST_BRIDGE(setOf(21318, 21319), listOf(Lane(Position(2398, 10258, 1), Position(2393, 10258, 1)))),
    ICE_TROLL_CAVE_WEST_BRIDGE(setOf(21316, 21317), listOf(Lane(Position(2385, 10264, 1), Position(2385, 10259, 1)))),

    // The hot vent doors between the outer and the inner city of the TzHaar.
    HOT_VENT_DOORS(setOf(30266),
                   listOf(Lane(Position(2457, 5120), Position(2457, 5118)),
                          Lane(Position(2436, 5121), Position(2436, 5119)),
                          Lane(Position(2474, 5138), Position(2474, 5136)),
                          Lane(Position(2493, 5174), Position(2495, 5174)),
                          Lane(Position(2494, 5157), Position(2496, 5157))),
                   CrossingRule.MOR_UL_REK, CrossingMove.BARRIER),

    // The wall of Elvarg's lair below the Karamja volcano.
    ELVARG_WALL(setOf(25161),
                listOf(Lane(Position(2845, 9635), Position(2847, 9635)),
                       Lane(Position(2845, 9636), Position(2847, 9636))),
                move = CrossingMove.RUBBLE);

    /**
     * A way through, with the tiles a player stands on before and after.
     */
    class Lane(val outside: Position, val inside: Position)

    /**
     * When a click on one of the objects counts.
     */
    val policy = InteractionPolicy(InteractionType.DISTANCE, distance)

    /**
     * How far from the end of a lane, in tiles, a click still leads through it.
     */
    private val reach = distance + 2

    /**
     * The numbers in the cache of the objects that are clicked.
     */
    val ids: Set<Int> by lazy { objects.map(ImportedObjects::number).toSet() }

    /**
     * The lane and the end of it that a player on [position] starts from, or `null` if none is near on their floor.
     * Ends as near as each other go by steps, so a player beside a wall starts from their own side of it.
     */
    fun nearest(position: Position): Pair<Position, Position>? =
        lanes.flatMap { listOf(it.outside to it.inside, it.inside to it.outside) }
            .filter { (from, _) -> from.z == position.z && from.computeLongestDistance(position) <= reach }
            .minWithOrNull(compareBy({ (from, _) -> from.computeLongestDistance(position) },
                                     { (from, _) -> abs(from.x - position.x) + abs(from.y - position.y) }))

    /**
     * Whether going from [from] to [to] leads in.
     */
    private fun isEntering(from: Position, to: Position) = lanes.any { it.outside == from && it.inside == to }

    /**
     * Takes [plr] across, after walking them to the end of the lane they stand nearer to.
     */
    fun use(plr: Player, obj: GameObject) {
        if (!ShortcutMoves.ready(plr) || obj.state != EntityState.ACTIVE) {
            return
        }
        val (from, to) = nearest(plr.position) ?: return
        val begin = {
            if (ShortcutMoves.ready(plr) && plr.position == from && obj.state == EntityState.ACTIVE &&
                rule.admit(plr, isEntering(from, to))) {
                val action = move.start(plr, from, to)
                action.onSuccess = {
                    if (xp > 0) {
                        plr.agility.addExperience(xp)
                    }
                }
                plr.submitAction(action)
            }
        }
        if (plr.position == from) begin() else plr.submitAction(AgilityApproach(plr, from) { begin() })
    }
}
