package com.yubi.mm;

import com.yubi.mm.engine.OrderBook;
import com.yubi.mm.model.*;
import com.yubi.mm.sim.MarketSimulator;
import com.yubi.mm.strategy.AdversarialMarketMaker;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InvariantTestSuite {

    @Test
    void testHardInventoryCeilingUnderToxicFlood() {
        int maxInv = 25;
        AdversarialMarketMaker mm = new AdversarialMarketMaker("MM_TEST", 0.1, 1.5, maxInv, 5, 5000.0, 0.01);

        for (int i = 0; i < 100; i++) {
            Quote q = mm.computeQuotes(100.0, 0.5);
            assertTrue(q.isValid(), "Quote must remain structurally valid");
            assertTrue(mm.getInventory() + q.bidSize() <= maxInv,
                    "Quoted bid size must never allow inventory to breach maxInventory");
            if (q.bidSize() > 0) {
                mm.onFill(Side.BID, q.bidPrice(), q.bidSize());
            }
        }
        assertEquals(maxInv, mm.getInventory(), "Inventory should clamp cleanly at exact maxInventory");
        Quote clampedQuote = mm.computeQuotes(100.0, 0.5);
        assertEquals(0, clampedQuote.bidSize(), "Bid size must be 0 when at max long inventory");
        assertTrue(clampedQuote.askSize() > 0, "Ask size must remain active to unwind inventory");
    }

    @Test
    void testNoCrossedQuotesUnderExtremeVolatilityAndToxicity() {
        AdversarialMarketMaker mm = new AdversarialMarketMaker("MM_TEST", 0.5, 1.2, 50, 5, 5000.0, 0.01);

        double[] shockPrices = {100.0, 145.0, 62.5, 210.0, 15.0, 100.0};
        for (double price : shockPrices) {
            for (int i = 0; i < 20; i++) {
                mm.onMarketTrade(i % 2 == 0 ? Side.BID : Side.ASK, 50);
                Quote q = mm.computeQuotes(price, 0.01);
                assertTrue(q.isValid(), "Quotes must never cross (bid < ask) under extreme price jumps");
                assertTrue(q.bidPrice() < q.askPrice(),
                        String.format("Crossed market detected: bid=%.2f >= ask=%.2f", q.bidPrice(), q.askPrice()));
            }
        }
    }

    @Test
    void testDrawdownCircuitBreakerHaltsQuoting() {
        double maxDrawdown = 100.0;
        AdversarialMarketMaker mm = new AdversarialMarketMaker("MM_TEST", 0.1, 1.5, 50, 5, maxDrawdown, 0.01);

        mm.onFill(Side.BID, 100.0, 20);
        mm.computeQuotes(100.0, 0.8);

        Quote haltedQuote = mm.computeQuotes(90.0, 0.7);
        assertTrue(haltedQuote.halted(), "Circuit breaker must trigger when drawdown exceeds threshold");
        assertEquals(0, haltedQuote.bidSize());
        assertEquals(0, haltedQuote.askSize());
    }

    @Test
    void testSelfTradePreventionInOrderBook() {
        OrderBook book = new OrderBook(0.01);
        book.processOrder(new Order(1, "YUBI_MM", Side.ASK, 100.05, 10, 1));
        List<OrderBook.Fill> fills = book.processOrder(new Order(2, "YUBI_MM", Side.BID, 100.05, 10, 2));

        assertTrue(fills.isEmpty(), "Orders from the same agentId must never self-trade");
    }

    @Test
    void testDeterministicReplayParity() {
        MarketSimulator.SimResult run1 = MarketSimulator.runSimulation(12345L, 10_000, true);
        MarketSimulator.SimResult run2 = MarketSimulator.runSimulation(12345L, 10_000, true);

        assertEquals(run1.finalPnL(), run2.finalPnL(), 1e-9, "PnL must be bit-for-bit deterministic");
        assertEquals(run1.maxAbsInventory(), run2.maxAbsInventory());
        assertEquals(run1.totalFills(), run2.totalFills());
        assertEquals(0, run1.invariantViolations());
    }
}
