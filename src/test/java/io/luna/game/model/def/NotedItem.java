package io.luna.game.model.def;

import java.util.OptionalInt;

/**
 * An item that knows its bank note, together with that note. The common item fixture leaves both out, so its items never
 * count as stacks that can be sold in a lot. Every test class shares the item definitions, so a class that needs one
 * closes it again after its last test.
 *
 * @author cbartram
 */
public final class NotedItem implements AutoCloseable {

    private final int id;

    private final OptionalInt before;

    private final NoteDefinition note;

    /**
     * Links an item to the note with the next id, as nearly all items have it.
     *
     * @param id The item's id.
     */
    public NotedItem(int id) throws ReflectiveOperationException {
        this.id = id;
        before = ItemDefinition.ALL.retrieve(id).getNotedId();
        note = new NoteDefinition(id + 1, id);
        link(id, OptionalInt.of(id + 1));
    }

    /**
     * Unlinks the item and removes the note.
     */
    @Override
    public void close() throws ReflectiveOperationException {
        link(id, before);
        note.close();
    }

    private static void link(int id, OptionalInt noteId) throws ReflectiveOperationException {
        var notedId = ItemDefinition.class.getDeclaredField("notedId");
        notedId.setAccessible(true);
        notedId.set(ItemDefinition.ALL.retrieve(id), noteId);
    }
}
