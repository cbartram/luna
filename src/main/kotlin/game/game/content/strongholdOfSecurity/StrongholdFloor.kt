package game.content.strongholdOfSecurity

import io.luna.game.model.Position

/**
 * The four floors of the Stronghold of Security. Objects and NPCs are named by their Old School numbers.
 *
 * @param doors The doors between the rooms, which ask their questions until the reward is claimed.
 * @param doorNpc The NPC whose face speaks for the doors.
 * @param portal The portal beside the entrance of the floor, which leads to the reward.
 * @param chest The chest with the reward.
 * @param treasureRoom Where the portal leads.
 * @param portalLevel The combat level that opens the portal without the reward, or `null` if only the reward does.
 * @param coins The coins in the chest.
 *
 * @author cbartram
 */
enum class StrongholdFloor(val doors: List<Int>, val doorNpc: Int, val portal: Int, val chest: Int,
                           val treasureRoom: Position, val portalLevel: Int?, val coins: Int) {
    VAULT_OF_WAR(doors = listOf(19206, 19207), doorNpc = 2494, portal = 20786, chest = 20656,
                 treasureRoom = Position(1906, 5222), portalLevel = 26, coins = 2000),
    CATACOMB_OF_FAMINE(doors = listOf(17009, 17100), doorNpc = 2495, portal = 19005, chest = 19000,
                       treasureRoom = Position(2020, 5215), portalLevel = 51, coins = 3000),
    PIT_OF_PESTILENCE(doors = listOf(23653, 23654), doorNpc = 2496, portal = 23707, chest = 23709,
                      treasureRoom = Position(2143, 5280), portalLevel = 76, coins = 5000),
    SEPULCHRE_OF_DEATH(doors = listOf(23727, 23728), doorNpc = 2497, portal = 23922, chest = 23731,
                       treasureRoom = Position(2343, 5214), portalLevel = null, coins = 0)
}
