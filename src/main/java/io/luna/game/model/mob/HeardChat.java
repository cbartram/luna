package io.luna.game.model.mob;

import io.luna.util.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * The public and private lines that recently reached one player, kept in memory so that a report of another player can
 * carry what the reporter saw. A player hears from one thread at a time, the game thread or the thread that encodes
 * their updates while the game thread waits for it.
 *
 * @author cbartram
 */
public final class HeardChat {

    /**
     * How long a line is kept, which is the span the report screen of the client names.
     */
    public static final long KEEP_MILLIS = 60_000;

    /**
     * The most senders one player holds lines of, counting public and private apart.
     */
    static final int CAPACITY = 300;

    /**
     * The most lines of each kind that are kept of one sender, and that a report carries.
     */
    static final int REPORTED_LINES = 10;

    /**
     * The longest text of a line.
     */
    private static final int TEXT_LENGTH = 80;

    /**
     * The longest packed text that is kept.
     */
    private static final int PACKED_LENGTH = 100;

    /**
     * Whose lines, and of which kind.
     *
     * @author cbartram
     */
    private record Source(long sender, boolean privateLine) {
    }

    /**
     * One line that reached the player.
     *
     * @author cbartram
     */
    private record Entry(long time, byte[] packed) {
    }

    /**
     * A line of a reported player.
     *
     * @author cbartram
     */
    public record Line(long time, String text) {
    }

    /**
     * The lines of each sender, oldest first, with the sender who has been silent longest at the front. A crowd cannot
     * push out the lines of somebody, since each sender has a limit of their own.
     */
    private final LinkedHashMap<Source, ArrayDeque<Entry>> sources = new LinkedHashMap<>(16, 0.75f, true);

    /**
     * Keeps a line.
     *
     * @param sender The username hash of who sent it.
     * @param privateLine If it was a private message.
     * @param packed The text as the client packs it.
     * @param now The time in milliseconds.
     */
    public void add(long sender, boolean privateLine, byte[] packed, long now) {
        var lines = sources.computeIfAbsent(new Source(sender, privateLine), key -> new ArrayDeque<>(2));
        if (lines.size() >= REPORTED_LINES) {
            lines.removeFirst();
        }
        lines.addLast(new Entry(now, Arrays.copyOf(packed, Math.min(packed.length, PACKED_LENGTH))));
        prune(now);
    }

    /**
     * Returns the newest lines of one sender, oldest first.
     *
     * @param sender The username hash of the sender.
     * @param privateLines If private messages are wanted, else public chat.
     * @param now The time in milliseconds.
     */
    public List<Line> from(long sender, boolean privateLines, long now) {
        var lines = new ArrayList<Line>();
        var entries = sources.get(new Source(sender, privateLines));
        if (entries != null) {
            for (var entry : entries) {
                if (now - entry.time <= KEEP_MILLIS) {
                    lines.add(new Line(entry.time, text(entry.packed)));
                }
            }
        }
        return lines;
    }

    /**
     * Unpacks a line. A client can send bytes that stand for no text.
     */
    private static String text(byte[] packed) {
        try {
            var text = StringUtils.unpackText(packed).trim();
            return text.length() > TEXT_LENGTH ? text.substring(0, TEXT_LENGTH) : text;
        } catch (IndexOutOfBoundsException e) {
            return "(unreadable)";
        }
    }

    /**
     * Drops the senders who have been silent too long, and the longest silent ones when there are too many.
     */
    private void prune(long now) {
        var silentFirst = sources.values().iterator();
        while (silentFirst.hasNext()) {
            var newest = silentFirst.next().peekLast();
            if (sources.size() <= CAPACITY && now - newest.time <= KEEP_MILLIS) {
                return;
            }
            silentFirst.remove();
        }
    }
}
