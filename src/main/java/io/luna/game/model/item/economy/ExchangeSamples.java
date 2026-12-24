package io.luna.game.model.item.economy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Turns the trades of the Grand Exchange since the last price update into the samples of that update.
 * <p>
 * All trades of the same two offers are one sample, in this update and in every later one while the server runs. What
 * has been sampled is not saved, so after a restart two offers can make one more sample. An offer that trades with
 * many others makes one sample of all of them, so that it is neither many samples of one account nor lost, see
 * {@link Sample}. The offer with the most counterparties is taken first, and every trade is part of exactly one sample.
 * <p>
 * Trades can be added from any thread. {@link #take()} belongs to the thread that updates the prices.
 *
 * @author cbartram
 */
final class ExchangeSamples {

    /**
     * The trades of two offers.
     *
     * @author cbartram
     */
    private record Offers(long buy, long sell) {
    }

    /**
     * The trades of two offers since the last update. Each offer keeps its price and the older one sets it, so all of
     * them were paid at the same price.
     *
     * @author cbartram
     */
    private static final class Fills {

        private final ExchangeFill first;
        private long quantity;
        private long time;
        private boolean sampled;

        private Fills(ExchangeFill first) {
            this.first = first;
        }
    }

    /**
     * One sample, which is attributed to two accounts. Its price is the average of what was paid in all of its trades.
     * Its quantity is what those two accounts traded with each other, so that it weighs no more than one trade by hand
     * between them.
     *
     * @author cbartram
     */
    static final class Sample {

        private final int itemId;
        private final String traderA;
        private final String traderB;
        private final double price;
        private final long quantity;
        private final long time;

        private Sample(List<Fills> fills, String traderA, String traderB, long quantity) {
            itemId = fills.getFirst().first.itemId();
            this.traderA = traderA;
            this.traderB = traderB;
            this.quantity = quantity;
            double coins = 0;
            long traded = 0;
            long last = 0;
            for (Fills it : fills) {
                coins += (double) it.quantity * it.first.price();
                traded += it.quantity;
                last = Math.max(last, it.time);
            }
            price = coins / traded;
            time = last;
        }

        double price() {
            return price;
        }

        int itemId() {
            return itemId;
        }

        String traderA() {
            return traderA;
        }

        String traderB() {
            return traderB;
        }

        long quantity() {
            return quantity;
        }

        long time() {
            return time;
        }
    }

    private final Queue<ExchangeFill> fills = new ConcurrentLinkedQueue<>();

    /**
     * The offers that ended without a trade.
     */
    private final Queue<Long> ended = new ConcurrentLinkedQueue<>();

    /**
     * The offers that have made their sample and can still trade with each other, which a used up buy limit causes.
     */
    private final Set<Offers> counted = new HashSet<>();

    void add(ExchangeFill fill) {
        fills.add(fill);
    }

    void end(long offer) {
        ended.add(offer);
    }

    boolean isEmpty() {
        return fills.isEmpty() && ended.isEmpty();
    }

    /**
     * The samples of everything that was added, in the order of their last trades. The limits on samples admit them in
     * this order.
     */
    List<Sample> take() {
        // Drained first, so that every trade of an offer in here is drained below.
        Set<Long> over = new HashSet<>();
        for (Long offer; (offer = ended.poll()) != null; ) {
            over.add(offer);
        }
        Map<Offers, Fills> traded = new LinkedHashMap<>();
        for (ExchangeFill fill; (fill = fills.poll()) != null; ) {
            if (!fill.buyOpen()) over.add(fill.buyOffer());
            if (!fill.sellOpen()) over.add(fill.sellOffer());
            var offers = new Offers(fill.buyOffer(), fill.sellOffer());
            if (counted.contains(offers)) continue;
            var sum = traded.get(offers);
            if (sum == null) {
                sum = new Fills(fill);
                traded.put(offers, sum);
            }
            sum.quantity += fill.quantity();
            sum.time = Math.max(sum.time, fill.time());
        }
        counted.addAll(traded.keySet());
        counted.removeIf(it -> over.contains(it.buy()) || over.contains(it.sell()));
        return combine(traded.values());
    }

    private static List<Sample> combine(Iterable<Fills> traded) {
        Map<Long, List<Fills>> byOffer = new HashMap<>();
        for (Fills it : traded) {
            byOffer.computeIfAbsent(it.first.buyOffer(), key -> new ArrayList<>()).add(it);
            byOffer.computeIfAbsent(it.first.sellOffer(), key -> new ArrayList<>()).add(it);
        }
        var busiest = new ArrayList<>(byOffer.entrySet());
        busiest.sort(Comparator.<Map.Entry<Long, List<Fills>>>comparingInt(it -> -it.getValue().size())
                .thenComparingLong(Map.Entry::getKey));
        List<Sample> samples = new ArrayList<>();
        for (var entry : busiest) {
            List<Fills> left = entry.getValue().stream().filter(it -> !it.sampled).toList();
            if (left.isEmpty()) continue;
            left.forEach(it -> it.sampled = true);
            // The account of this offer, and the one that traded the most with it.
            boolean buying = left.getFirst().first.buyOffer() == entry.getKey();
            String owner = buying ? left.getFirst().first.buyer() : left.getFirst().first.seller();
            Map<String, Long> partners = new LinkedHashMap<>();
            for (Fills it : left) {
                partners.merge(buying ? it.first.seller() : it.first.buyer(), it.quantity, Long::sum);
            }
            var largest = partners.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
            samples.add(new Sample(left, owner, largest.getKey(), largest.getValue()));
        }
        samples.sort(Comparator.comparingLong(Sample::time));
        return samples;
    }
}
