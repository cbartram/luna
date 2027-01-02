package io.luna.game.cache.map;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.Multimaps;
import io.luna.game.model.Region;
import org.jetbrains.annotations.NotNull;

import java.util.Iterator;

/**
 * Immutable collection of all decoded {@link MapObject} placements.
 * <p>
 * Backed by an {@link ImmutableList} for compact storage and fast iteration.
 *
 * @author lare96
 */
public final class MapObjectSet implements Iterable<MapObject> {

    /**
     * All decoded object placements.
     */
    private final ImmutableList<MapObject> objects;

    /**
     * The placements by the region they stand in, built on the first request.
     */
    private ImmutableListMultimap<Region, MapObject> regions;

    /**
     * Creates a new {@link MapObjectSet}.
     *
     * @param objects All decoded object placements.
     */
    public MapObjectSet(ImmutableList<MapObject> objects) {
        this.objects = objects;
    }

    @NotNull
    @Override
    public Iterator<MapObject> iterator() {
        return objects.iterator();
    }

    /**
     * @return The underlying immutable list of decoded object placements.
     */
    public ImmutableList<MapObject> getObjects() {
        return objects;
    }

    /**
     * Retrieves the placements of one region, without going through those of the whole world. Only the game thread may
     * call this.
     *
     * @param region The region.
     * @return The object placements on every plane of {@code region}.
     */
    public ImmutableList<MapObject> getObjects(Region region) {
        if (regions == null) {
            regions = Multimaps.index(objects, object -> object.getPosition().getRegion());
        }
        return regions.get(region);
    }
}
