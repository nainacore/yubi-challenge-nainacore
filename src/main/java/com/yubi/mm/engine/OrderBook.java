package com.yubi.mm.engine;

import com.yubi.mm.model.*;
import java.util.*;

public class OrderBook {
    private final TreeMap<Double, ArrayDeque<Order>> bids = new TreeMap<>(Comparator.reverseOrder());
    private final TreeMap<Double, ArrayDeque<Order>> asks = new TreeMap<>();
    private final double tickSize;

    public OrderBook(double tickSize) {
        this.tickSize = tickSize;
    }

    public double roundTick(double price) {
        return Math.round(price / tickSize) * tickSize;
    }

    public record Fill(String makerId, String takerId, Side takerSide, double price, int quantity) {}

    public List<Fill> processOrder(Order incoming) {
        List<Fill> fills = new ArrayList<>();
        int remaining = incoming.quantity();
        double limitPrice = roundTick(incoming.price());

        if (incoming.side() == Side.BID) {
            while (remaining > 0 && !asks.isEmpty() && asks.firstKey() <= limitPrice) {
                var bestAskLevel = asks.firstEntry();
                remaining = matchAtLevel(incoming, bestAskLevel.getValue(), bestAskLevel.getKey(), remaining, fills);
                if (bestAskLevel.getValue().isEmpty()) {
                    asks.pollFirstEntry();
                }
            }
            if (remaining > 0) {
                bids.computeIfAbsent(limitPrice, k -> new ArrayDeque<>())
                    .addLast(new Order(incoming.id(), incoming.agentId(), Side.BID, limitPrice, remaining, incoming.timestampNs()));
            }
        } else {
            while (remaining > 0 && !bids.isEmpty() && bids.firstKey() >= limitPrice) {
                var bestBidLevel = bids.firstEntry();
                remaining = matchAtLevel(incoming, bestBidLevel.getValue(), bestBidLevel.getKey(), remaining, fills);
                if (bestBidLevel.getValue().isEmpty()) {
                    bids.pollFirstEntry();
                }
            }
            if (remaining > 0) {
                asks.computeIfAbsent(limitPrice, k -> new ArrayDeque<>())
                    .addLast(new Order(incoming.id(), incoming.agentId(), Side.ASK, limitPrice, remaining, incoming.timestampNs()));
            }
        }
        return fills;
    }

    private int matchAtLevel(Order taker, ArrayDeque<Order> levelQueue, double matchPrice, int remaining, List<Fill> fills) {
        while (remaining > 0 && !levelQueue.isEmpty()) {
            Order resting = levelQueue.peekFirst();
            if (resting.agentId().equals(taker.agentId())) {
                levelQueue.pollFirst();
                continue;
            }
            int traded = Math.min(remaining, resting.quantity());
            fills.add(new Fill(resting.agentId(), taker.agentId(), taker.side(), matchPrice, traded));
            remaining -= traded;
            levelQueue.pollFirst();
            if (resting.quantity() > traded) {
                levelQueue.addFirst(new Order(resting.id(), resting.agentId(), resting.side(), resting.price(),
                        resting.quantity() - traded, resting.timestampNs()));
            }
        }
        return remaining;
    }

    public void cancelAgentOrders(String agentId) {
        cleanSide(bids, agentId);
        cleanSide(asks, agentId);
    }

    private void cleanSide(TreeMap<Double, ArrayDeque<Order>> book, String agentId) {
        book.entrySet().removeIf(entry -> {
            ArrayDeque<Order> q = entry.getValue();
            q.removeIf(o -> o.agentId().equals(agentId));
            return q.isEmpty();
        });
    }

    public double getBestBid() { return bids.isEmpty() ? Double.NaN : bids.firstKey(); }
    public double getBestAsk() { return asks.isEmpty() ? Double.NaN : asks.firstKey(); }
    public double getMidPrice(double fallback) {
        if (bids.isEmpty() || asks.isEmpty()) return fallback;
        return (bids.firstKey() + asks.firstKey()) / 2.0;
    }
}
