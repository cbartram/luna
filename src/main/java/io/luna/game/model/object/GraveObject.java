package io.luna.game.model.object;

import io.luna.LunaContext;
import io.luna.game.model.Position;
import io.luna.game.model.chunk.ChunkUpdatableView;
import io.luna.game.model.mob.Player;

/**
 * The {@link GameObject} that marks the grave of a player. Only its owner sees it and can click it, and it adds no
 * collision, so that it never stands in anybody's way.
 *
 * @author cbartram
 */
public final class GraveObject extends GameObject {

    /**
     * The player whose items the grave holds.
     */
    private final Player owner;

    /**
     * Creates a new {@link GraveObject}, which still has to be registered with the world.
     *
     * @param context The context.
     * @param id The object id of the grave.
     * @param position Where the grave stands.
     * @param owner The player whose items the grave holds.
     */
    public GraveObject(LunaContext context, int id, Position position, Player owner) {
        super(context, id, position, ObjectType.DEFAULT, ObjectDirection.WEST, ChunkUpdatableView.localView(owner), true);
        this.owner = owner;
    }

    /**
     * @return The player whose items the grave holds.
     */
    public Player getOwner() {
        return owner;
    }
}
