package com.yubi.mm.sim;

import com.yubi.mm.engine.OrderBook;
import com.yubi.mm.model.*;
import com.yubi.mm.strategy.AdversarialMarketMaker;

import java.util.*;

public class MarketSimulator {

    public record SimResult(
            String strategyName,
            double finalPnL,
            double sharpeRatio,
            double maxDrawdown,
            int maxAbsInventory,
            long p50LatencyNs,
            long p99LatencyNs,
            int totalFills,
            int invariantViolations
    ) {}

    public static SimResult runSimulation(long seed, int totalTicks, boolean enableAdversarialDefense) {
        Random rng = new Random(seed);
        double tickSize = 0.01;
        OrderBook book = new OrderBook(tickSize);

        AdversarialMarketMaker mm = enableAdversarialDefense
                ? new AdversarialMarketMaker("YUBI_MM", 0.12, 1.5, 50, 5, 850.0, tickSize)
                : new AdversarialMarketMaker("BASELINE_MM", 0.001, 1.5, 500, 5, 100000.0, tickSize);

        double latentFairPrice = 100.00;
        long orderIdSeq = 1;
        int maxAbsInv = 0;
        int totalFills = 0;
        int invariantViolations = 0;

        List<Long> quoteLatenciesNs = new ArrayList<>(totalTicks);
        List<Double> tickReturns = new ArrayList<>(totalTicks);
        double prevPnL = 0.0;
        double peakPnL = 0.0;
        double maxDrawdown = 0.0;

        book.processOrder(new Order(orderIdSeq++, "SEED_LP", Side.BID, 99.90, 20, 0));
        book.processOrder(new Order(orderIdSeq++, "SEED_LP", Side.ASK, 100.10, 20, 0));

        for (int t = 1; t <= totalTicks; t++) {
            boolean informedJump = rng.nextDouble() < 0.03;
            double jumpShock = informedJump ? (rng.nextBoolean() ? 0.35 : -0.35) : 0.0;
            double normalShock = rng.nextGaussian() * 0.04;
            latentFairPrice = Math.max(10.0, latentFairPrice + normalShock + jumpShock);

            double timeRemaining = 1.0 - ((double) t / totalTicks);
            double observedMid = book.getMidPrice(latentFairPrice);

            long startNs = System.nanoTime();
            book.cancelAgentOrders(mm.getAgentId());
            Quote q = mm.computeQuotes(observedMid, timeRemaining);
            if (!q.halted()) {
                if (q.bidSize() > 0) {
                    List<OrderBook.Fill> f = book.processOrder(
                            new Order(orderIdSeq++, mm.getAgentId(), Side.BID, q.bidPrice(), q.bidSize(), t));
                    totalFills += applyFills(mm, f);
                }
                if (q.askSize() > 0) {
                    List<OrderBook.Fill> f = book.processOrder(
                            new Order(orderIdSeq++, mm.getAgentId(), Side.ASK, q.askPrice(), q.askSize(), t));
                    totalFills += applyFills(mm, f);
                }
            }
            long elapsedNs = System.nanoTime() - startNs;
            if (t > 2000) {
                quoteLatenciesNs.add(elapsedNs);
            }

            if (!q.isValid() || Math.abs(mm.getInventory()) > (enableAdversarialDefense ? 50 : 500)) {
                invariantViolations++;
            }

            if (informedJump) {
                Side sniperSide = jumpShock > 0 ? Side.BID : Side.ASK;
                double aggressivePrice = sniperSide == Side.BID ? latentFairPrice + 0.50 : latentFairPrice - 0.50;
                List<OrderBook.Fill> fills = book.processOrder(
                        new Order(orderIdSeq++, "TOXIC_SNIPER", sniperSide, aggressivePrice, 8, t));
                mm.onMarketTrade(sniperSide, 8);
                totalFills += applyFills(mm, fills);
            }

            if (t % 10 == 0) {
                book.cancelAgentOrders("SPOOFER");
                Side spoofSide = rng.nextBoolean() ? Side.BID : Side.ASK;
                double spoofPrice = spoofSide == Side.BID ? latentFairPrice - 0.05 : latentFairPrice + 0.05;
                book.processOrder(new Order(orderIdSeq++, "SPOOFER", spoofSide, spoofPrice, 50, t));
            }

            Side noiseSide = rng.nextBoolean() ? Side.BID : Side.ASK;
            double noiseOffset = (rng.nextGaussian() * 0.08);
            double noisePrice = book.roundTick(latentFairPrice + noiseOffset);
            List<OrderBook.Fill> noiseFills = book.processOrder(
                    new Order(orderIdSeq++, "NOISE_TRADER", noiseSide, noisePrice, 1 + rng.nextInt(4), t));
            mm.onMarketTrade(noiseSide, 2);
            totalFills += applyFills(mm, noiseFills);

            if (Double.isNaN(book.getBestBid()) || Double.isNaN(book.getBestAsk())) {
                book.processOrder(new Order(orderIdSeq++, "SEED_LP", Side.BID, book.roundTick(latentFairPrice - 0.15), 10, t));
                book.processOrder(new Order(orderIdSeq++, "SEED_LP", Side.ASK, book.roundTick(latentFairPrice + 0.15), 10, t));
            }

            maxAbsInv = Math.max(maxAbsInv, Math.abs(mm.getInventory()));
            double mtmPnL = mm.getMarkToMarketPnL(latentFairPrice);
            peakPnL = Math.max(peakPnL, mtmPnL);
            maxDrawdown = Math.max(maxDrawdown, peakPnL - mtmPnL);
            tickReturns.add(mtmPnL - prevPnL);
            prevPnL = mtmPnL;
        }

        Collections.sort(quoteLatenciesNs);
        long p50 = quoteLatenciesNs.get((int) (quoteLatenciesNs.size() * 0.50));
        long p99 = quoteLatenciesNs.get((int) (quoteLatenciesNs.size() * 0.99));
        double sharpe = computeAnnualizedSharpe(tickReturns);

        return new SimResult(
                mm.getAgentId(),
                mm.getMarkToMarketPnL(latentFairPrice),
                sharpe,
                maxDrawdown,
                maxAbsInv,
                p50,
                p99,
                totalFills,
                invariantViolations
        );
    }

    private static int applyFills(AdversarialMarketMaker mm, List<OrderBook.Fill> fills) {
        int count = 0;
        for (OrderBook.Fill f : fills) {
            if (f.makerId().equals(mm.getAgentId())) {
                Side ourSide = (f.takerSide() == Side.BID) ? Side.ASK : Side.BID;
                mm.onFill(ourSide, f.price(), f.quantity());
                count++;
            } else if (f.takerId().equals(mm.getAgentId())) {
                mm.onFill(f.takerSide(), f.price(), f.quantity());
                count++;
            }
        }
        return count;
    }

    private static double computeAnnualizedSharpe(List<Double> returns) {
        if (returns.isEmpty()) return 0.0;
        double mean = returns.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double variance = returns.stream().mapToDouble(r -> Math.pow(r - mean, 2)).average().orElse(0.0);
        double std = Math.sqrt(variance);
        if (std < 1e-9) return 0.0;
        return (mean / std) * Math.sqrt(252.0 * 390.0);
    }
}
