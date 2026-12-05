package com.yubi.mm.strategy;

import com.yubi.mm.model.Quote;
import com.yubi.mm.model.Side;

public class AdversarialMarketMaker {
    private final String agentId;
    private final double gamma;
    private final double kappa;
    private final int maxInventory;
    private final int baseQuoteSize;
    private final double maxDrawdown;
    private final double tickSize;

    private int inventory = 0;
    private double cash = 0.0;
    private double peakPnL = 0.0;
    private double lastMid = Double.NaN;
    private double ewmaVariance = 0.0004;
    private double signedFlowImbalance = 0.0;
    private boolean circuitBroken = false;

    public AdversarialMarketMaker(String agentId, double gamma, double kappa,
                                  int maxInventory, int baseQuoteSize, double maxDrawdown, double tickSize) {
        this.agentId = agentId;
        this.gamma = gamma;
        this.kappa = kappa;
        this.maxInventory = maxInventory;
        this.baseQuoteSize = baseQuoteSize;
        this.maxDrawdown = maxDrawdown;
        this.tickSize = tickSize;
    }

    public void onMarketTrade(Side aggressorSide, int quantity) {
        double sign = (aggressorSide == Side.BID) ? 1.0 : -1.0;
        signedFlowImbalance = 0.85 * signedFlowImbalance + 0.15 * sign;
        signedFlowImbalance = Math.max(-1.0, Math.min(1.0, signedFlowImbalance));
    }

    public void onFill(Side ourSide, double fillPrice, int quantity) {
        if (ourSide == Side.BID) {
            inventory += quantity;
            cash -= fillPrice * quantity;
        } else {
            inventory -= quantity;
            cash += fillPrice * quantity;
        }
    }

    public double getMarkToMarketPnL(double currentMid) {
        return cash + (inventory * currentMid);
    }

    public Quote computeQuotes(double midPrice, double normalizedTimeRemaining) {
        if (Double.isNaN(midPrice) || midPrice <= 0) {
            return new Quote(0, 0, 0, 0, true);
        }

        if (!Double.isNaN(lastMid)) {
            double ret = (midPrice - lastMid) / lastMid;
            ewmaVariance = 0.94 * ewmaVariance + 0.06 * (ret * ret);
        }
        lastMid = midPrice;

        double currentPnL = getMarkToMarketPnL(midPrice);
        peakPnL = Math.max(peakPnL, currentPnL);
        if (peakPnL - currentPnL > maxDrawdown) {
            circuitBroken = true;
        }
        if (circuitBroken) {
            return new Quote(0, 0, 0, 0, true);
        }

        double tau = Math.max(0.05, normalizedTimeRemaining);
        double sigmaSqPrice = ewmaVariance * midPrice * midPrice;

        double reservationPrice = midPrice - (inventory * gamma * sigmaSqPrice * tau);
        double optimalSpread = (gamma * sigmaSqPrice * tau) + (2.0 / gamma) * Math.log(1.0 + (gamma / kappa));
        double halfSpread = Math.max(tickSize, optimalSpread / 2.0);

        double toxicityMultiplier = 1.8;
        double askSkew = halfSpread * (1.0 + Math.max(0.0, signedFlowImbalance) * toxicityMultiplier);
        double bidSkew = halfSpread * (1.0 + Math.max(0.0, -signedFlowImbalance) * toxicityMultiplier);

        double rawBid = reservationPrice - bidSkew;
        double rawAsk = reservationPrice + askSkew;

        double bidPrice = Math.max(tickSize, Math.floor(rawBid / tickSize) * tickSize);
        double askPrice = Math.ceil(rawAsk / tickSize) * tickSize;

        if (bidPrice >= askPrice) {
            askPrice = bidPrice + tickSize;
        }

        int bidSize = (inventory >= maxInventory) ? 0 : Math.min(baseQuoteSize, maxInventory - inventory);
        int askSize = (inventory <= -maxInventory) ? 0 : Math.min(baseQuoteSize, maxInventory + inventory);

        return new Quote(bidPrice, bidSize, askPrice, askSize, false);
    }

    public int getInventory() { return inventory; }
    public double getCash() { return cash; }
    public String getAgentId() { return agentId; }
}
