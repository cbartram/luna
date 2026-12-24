package io.luna.game.persistence;

import api.attr.Attr;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.luna.game.model.mob.PlayerCredentials;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * A write-ahead journal for trade and logout snapshots. Both sides of a trade enter the same atomic replacement.
 * A snapshot stays in the journal until its account store has accepted it.
 * <p>
 * Beside the snapshots it keeps the changes of the Grand Exchange that moved items or coins into or out of those
 * accounts, each as the line of the exchange's log. A change and the snapshots staged with it enter the file in the same
 * replacement. A newer snapshot of an account replaces the older one and leaves the changes alone; a change stays until
 * it is {@link #discard discarded}, which is only done once the exchange's own files have it.
 * <p>
 * While there are changes, {@code players} also holds the entry {@link #GUARD}, whose name is no account name. A server
 * that does not know the changes would drop them with its next write, so it has to refuse the file, which it does for
 * that name. Without changes the file has no such entry.
 *
 * @author lare96
 */
final class PlayerSaveJournal {

    /**
     * A snapshot and the exact JSON to replay, including types and numeric values in nested save data.
     *
     * @author lare96
     */
    record Entry(PlayerData data, JsonObject json) {
    }

    /**
     * The entry of {@code players} that stops a server which cannot keep the exchange changes of the file.
     */
    private static final String GUARD = "!exchange";

    private final Path file;

    /**
     * Only this lock is used on the game thread. It never spans serialization or disk I/O.
     */
    private final Object stagingLock = new Object();
    private Map<String, PlayerData> staged = new LinkedHashMap<>();
    private final List<CompletableFuture<Void>> stagedReceipts = new ArrayList<>();
    private final Map<String, PlayerData> unflushed = new LinkedHashMap<>();
    private final List<CompletableFuture<Void>> unflushedReceipts = new ArrayList<>();
    private Map<String, Entry> durable = new LinkedHashMap<>();
    private final List<String> stagedChanges = new ArrayList<>();
    private final List<String> stagedDiscards = new ArrayList<>();
    private final Set<String> unflushedChanges = new LinkedHashSet<>();
    private final Set<String> unflushedDiscards = new LinkedHashSet<>();
    private Set<String> durableChanges = new LinkedHashSet<>();

    PlayerSaveJournal(Path file) {
        this.file = file;
    }

    /**
     * Stages the snapshots as a group. A newer snapshot of an account already includes its earlier transfers.
     */
    void stage(PlayerData... snapshots) {
        stage(null, snapshots);
    }

    /**
     * Links a settlement receipt to the batch containing its account snapshots.
     */
    void stage(CompletableFuture<Void> receipt, PlayerData... snapshots) {
        stage(receipt, List.of(), snapshots);
    }

    /**
     * Stages exchange changes together with the snapshots that they belong to, so that one replacement has both.
     */
    void stage(CompletableFuture<Void> receipt, List<String> changes, PlayerData... snapshots) {
        synchronized (stagingLock) {
            stagedChanges.addAll(changes);
            for (PlayerData data : snapshots) {
                if (data != null) {
                    staged.put(data.getUsername(), data);
                }
            }
            if (receipt != null) {
                stagedReceipts.add(receipt);
            }
        }
    }

    /**
     * Drops exchange changes with the next replacement of the file.
     */
    void discard(List<String> changes) {
        synchronized (stagingLock) {
            stagedDiscards.addAll(changes);
        }
    }

    /**
     * The exchange changes that are in the file, in the order in which they were staged.
     */
    synchronized List<String> changes() {
        return List.copyOf(durableChanges);
    }

    /**
     * Reads the journal before the world opens. An unreadable record must stop recovery and startup.
     */
    synchronized void load(GameSerializer serializer) throws IOException {
        String contents;
        try {
            contents = Files.readString(file);
        } catch (NoSuchFileException absent) {
            return;
        }
        try {
            var root = JsonParser.parseString(contents).getAsJsonObject();
            var players = root.getAsJsonObject("players");
            var changes = root.has("exchange") ? root.getAsJsonArray("exchange") : new JsonArray();
            if (players.isEmpty() && changes.isEmpty()) {
                return;
            }
            if (!root.get("serializer").getAsString().equals(serializer.getClass().getName())) {
                throw new IllegalStateException("The journal belongs to a different game serializer.");
            }
            var gson = Attr.gson();
            for (var entry : players.entrySet()) {
                String username = entry.getKey();
                if (username.equals(GUARD)) {
                    continue;
                }
                if (!username.equals(PlayerCredentials.canonicalUsername(username).orElse(null))) {
                    throw new IllegalStateException("Invalid recovery account name.");
                }
                var snapshot = entry.getValue().getAsJsonObject();
                var json = snapshot.getAsJsonObject("snapshot");
                var data = gson.fromJson(json, PlayerData.class);
                data.isBot = snapshot.get("bot").getAsBoolean();
                durable.put(username, new Entry(data, json));
            }
            for (var change : changes) {
                durableChanges.add(change.getAsString());
            }
        } catch (RuntimeException error) {
            throw new IOException("Could not read the player save journal at " + file, error);
        }
    }

    /**
     * Publishes all staged snapshots before any account can write game state that depends on them.
     */
    synchronized void flush(GameSerializer serializer) {
        Map<String, PlayerData> batch;
        synchronized (stagingLock) {
            batch = Map.of();
            if (!staged.isEmpty()) {
                batch = staged;
                staged = new LinkedHashMap<>();
                unflushedReceipts.addAll(stagedReceipts);
                stagedReceipts.clear();
            }
            unflushedChanges.addAll(stagedChanges);
            stagedChanges.clear();
            unflushedDiscards.addAll(stagedDiscards);
            stagedDiscards.clear();
        }
        unflushed.putAll(batch);
        if (unflushed.isEmpty() && unflushedChanges.isEmpty() && unflushedDiscards.isEmpty()) {
            return;
        }
        var gson = Attr.gson();
        Map<String, Entry> next = new LinkedHashMap<>(durable);
        unflushed.forEach((name, data) ->
                next.put(name, new Entry(data, JsonParser.parseString(gson.toJson(data)).getAsJsonObject())));
        Set<String> nextChanges = new LinkedHashSet<>(durableChanges);
        nextChanges.addAll(unflushedChanges);
        nextChanges.removeAll(unflushedDiscards);
        store(serializer, next, nextChanges);
        unflushed.clear();
        unflushedChanges.clear();
        unflushedDiscards.clear();
        unflushedReceipts.forEach(receipt -> receipt.complete(null));
        unflushedReceipts.clear();
    }

    synchronized Set<String> accounts() {
        return Set.copyOf(durable.keySet());
    }

    synchronized Entry get(String username) {
        return durable.get(username);
    }

    /**
     * Removes a completed snapshot without dropping a newer one published during the account write.
     */
    synchronized void clear(GameSerializer serializer, String username, Entry entry) {
        if (durable.get(username) == entry) {
            Map<String, Entry> next = new LinkedHashMap<>(durable);
            next.remove(username);
            store(serializer, next, durableChanges);
        }
    }

    private void store(GameSerializer serializer, Map<String, Entry> next, Set<String> nextChanges) {
        var players = new JsonObject();
        if (!nextChanges.isEmpty()) {
            players.add(GUARD, new JsonObject());
        }
        next.forEach((name, entry) -> {
            var player = new JsonObject();
            player.addProperty("bot", Boolean.TRUE.equals(entry.data().isBot));
            player.add("snapshot", entry.json());
            players.add(name, player);
        });
        var root = new JsonObject();
        root.addProperty("serializer", serializer.getClass().getName());
        root.add("players", players);
        // Without changes the file is as it is without an exchange.
        if (!nextChanges.isEmpty()) {
            var changes = new JsonArray();
            nextChanges.forEach(changes::add);
            root.add("exchange", changes);
        }
        try {
            JsonGameSerializer.writeAtomically(file, root.toString());
        } catch (IOException error) {
            throw new UncheckedIOException("Could not persist the player save journal at " + file, error);
        }
        durable = next;
        durableChanges = nextChanges;
    }
}
