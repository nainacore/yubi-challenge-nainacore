package com.yubi.mm;

import com.yubi.mm.sim.MarketSimulator;
import com.yubi.mm.sim.MarketSimulator.SimResult;

public class Main {
    public static void main(String[] args) {
        System.out.println("=========================================================================");
        System.out.println(" YUBI ENGINEERING CHALLENGE - PROBLEM 3: ADVERSARIAL MARKET-MAKING AGENT ");
        System.out.println("=========================================================================");

        long[] seeds = {42L, 108L, 2026L, 7777L, 9999L};
        int ticksPerRun = 50_000;

        System.out.printf("Running %d-tick adversarial simulation across %d deterministic seeds...%n%n",
                ticksPerRun, seeds.length);

        System.out.printf("%-6s | %-12s | %10s | %8s | %10s | %7s | %8s | %8s | %10s%n",
                "Seed", "Agent", "Net PnL", "Sharpe", "Max DD", "MaxInv", "p50 (ns)", "p99 (ns)", "Violations");
        System.out.println("---------------------------------------------------------------------------------------------------");

        int totalViolations = 0;

        for (long seed : seeds) {
            SimResult baseline = MarketSimulator.runSimulation(seed, ticksPerRun, false);
            SimResult defended = MarketSimulator.runSimulation(seed, ticksPerRun, true);

            printRow(seed, baseline);
            printRow(seed, defended);
            System.out.println("---------------------------------------------------------------------------------------------------");

            totalViolations += defended.invariantViolations();
        }

        if (totalViolations > 0) {
            System.err.println("CRITICAL FAILURE: Invariant violations detected: " + totalViolations);
            System.exit(1);
        }

        System.out.println("SUCCESS: All adversarial stress runs completed with 0 invariant violations.");
    }

    private static void printRow(long seed, SimResult r) {
        System.out.printf("%-6d | %-12s | %10.2f | %8.2f | %10.2f | %7d | %8d | %8d | %10d%n",
                seed, r.strategyName(), r.finalPnL(), r.sharpeRatio(), r.maxDrawdown(),
                r.maxAbsInventory(), r.p50LatencyNs(), r.p99LatencyNs(), r.invariantViolations());
    }
}
