package io.luna.game.model.path.route;

import api.bot.webwalk.plan.PathfinderWalkEstimator;
import io.luna.game.model.Position;
import io.luna.game.model.path.PathResultType;
import org.junit.jupiter.api.Test;

import static io.luna.game.model.collision.CollisionFlag.LOC;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests which walks the bots' trip planner accepts.
 *
 * @author cbartram
 */
class WalkEstimatorTest {

    private static final Position START = new Position(100, 100);
    private static final Position END = new Position(100, 110);

    private final TestMap map = new TestMap();

    /**
     * Puts a wall between start and end that can only be passed at its east end, a number of tiles from the start.
     */
    private void wallWithGapAt(int tiles) {
        map.fill(20, 105, 80 + tiles, 1, LOC);
    }

    private Integer ticks() {
        return new PathfinderWalkEstimator(map.manager(), null).ticks(START, END);
    }

    @Test
    void aWalkAroundAWallIsAccepted() {
        wallWithGapAt(30);
        assertNotNull(ticks());
    }

    @Test
    void aDetourThatFitsFromAFewTilesShortIsAccepted() {
        wallWithGapAt(PathfinderWalkEstimator.MAX_DETOUR);
        assertNotNull(ticks());
    }

    @Test
    void aDetourThatOnlyFitsFromTheExactStartIsRefused() {
        wallWithGapAt(PathfinderWalkEstimator.MAX_DETOUR + 1);
        var exact = new RoutePathfinder(map.manager(), 1, 0, RouteStrategy.NORMAL).findExact(START, END);
        assertEquals(PathResultType.COMPLETE, exact.getType());
        assertNull(ticks());
    }

    @Test
    void anAcceptedDetourCanBeWalkedFromThreeTilesShort() {
        wallWithGapAt(PathfinderWalkEstimator.MAX_DETOUR);
        var pathfinder = new RoutePathfinder(map.manager(), 1, 0, RouteStrategy.NORMAL);
        assertEquals(PathResultType.COMPLETE, pathfinder.findExact(START.translate(-3, 0), END).getType());
        assertNotEquals(PathResultType.COMPLETE, pathfinder.findExact(START.translate(-4, 0), END).getType());
    }
}
