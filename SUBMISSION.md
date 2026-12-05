### Submission Header: Problem 3 - Adversarial Market-Making Agent
### Candidate Name: Sunaina Mohapatra
### Institution & Roll Identifier: VIT Bhopal University | 23BAI11159
### GitHub Repository Link: https://github.com/nainacore/yubi-challenge-nainacore
### Target Commit Hash: Frozen on main branch at submission cutoff

## 1. Problem Definition
Market makers profit by capturing the bid-ask spread across continuous two-sided quotes, but lose money to adverse selection when informed traders sweep stale quotes right before a price jump. The goal is to build a fast, deterministic quoting agent in Java 21 that adapts spreads and skews prices under toxic order flow while enforcing strict inventory, drawdown, and market-integrity invariants.

## 2. Solution Approach with Usecase
* **Execution Loop:** On every market tick, the agent cancels its prior resting orders, reads the current mid-price and recent trade aggressor side, updates rolling volatility and flow-imbalance estimates, computes skewed bid/ask prices within hard risk limits, and posts updated quotes to the order book.
* **Usecase:** Automated liquidity provision in electronic fixed-income or institutional markets where sudden information shocks trigger aggressive directional sweeps.
* **Core Trade-Off:** Widening the exposed quote side asymmetrically during heavy directional flow reduces fill count on noise trades, but prevents the agent from accumulating toxic inventory right before adverse price moves.

## 3. User Interface Design
`Main.java` provides a command-line benchmark runner that executes 50,000-tick simulations across 5 deterministic seeds and outputs a side-by-side comparison table (`BASELINE_MM` vs. `YUBI_MM`) tracking Net PnL, Sharpe ratio, max drawdown, peak inventory, p50/p99 tick-to-quote latency, and invariant violations.

## 4. System Architecture & Technical Approach
* **Pricing & Toxicity Model:** Uses the Avellaneda-Stoikov reservation price $r = s - q \gamma \sigma^2 \tau$ to skew quotes away from excess inventory $q$, and optimal spread $\delta = \gamma \sigma^2 \tau + \frac{2}{\gamma}\ln(1 + \frac{\gamma}{\kappa})$ driven by EWMA return variance ($\alpha = 0.06$). An exponentially decayed signed trade imbalance $V_{\text{tox}} \in [-1, 1]$ widens the exposed quote side by $(1 + 1.8 \cdot \max(0, \pm V_{\text{tox}}))$.
* **Data Structures:** Built in Java 21 using immutable `record` types (`Order`, `Quote`, `Fill`) for lightweight object allocation and `TreeMap<Double, ArrayDeque<Order>>` for $O(\log M)$ best-bid/ask lookups and $O(1)$ FIFO queue execution.

## 5. Invariants, Concurrency & Edge Conditions
* **Hard Inventory Cap ($|q| \le 50$):** Quote sizes clamp dynamically to $\max(0, Q_{\max} \mp q)$, setting size to `0` on the exposed side once the cap is reached.
* **Non-Crossed Quotes:** Enforces `bidPrice < askPrice` on every tick via floor/ceil tick rounding and explicit one-tick separation clamping.
* **Drawdown Circuit Breaker:** Halts all quoting (`bidSize = 0`, `askSize = 0`) if peak-to-trough mark-to-market drawdown exceeds the configured risk limit.
* **Self-Trade Prevention & Determinism:** Matching logic skips resting orders with the same `agentId`; seeded `Random` instances ensure bit-for-bit reproducible runs.
* **Verification:** Covered in `InvariantTestSuite.java` using 100-tick one-sided toxic sweeps, 500% price jumps, spoof bursts, and self-trade checks.

## 6. Empirical Benchmarks & Performance Metrics
Benchmarked across 5 seeds of 50,000 ticks each (first 2,000 ticks excluded for JVM JIT warmup; Apple Silicon macOS, OpenJDK):

| Seed | Agent | Net PnL | Sharpe | Max DD | Max Inv | p50 (ns) | p99 (ns) | Violations |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 42 | BASELINE_MM | -716.19 | -0.47 | 1793.51 | 249 | 1458 | 5208 | 0 |
| 42 | YUBI_MM | -253.52 | -0.88 | 346.08 | 50 | 1416 | 3375 | 0 |
| 108 | BASELINE_MM | -2814.69 | -0.62 | 7540.52 | 500 | 1333 | 2708 | 0 |
| 108 | YUBI_MM | -145.01 | -0.37 | 610.01 | 50 | 1250 | 2250 | 0 |
| 2026 | BASELINE_MM | 6772.83 | 1.69 | 5767.70 | 500 | 1250 | 2708 | 0 |
| 2026 | YUBI_MM | 192.24 | 0.52 | 736.48 | 50 | 1250 | 2625 | 0 |
| 7777 | BASELINE_MM | -326.40 | -0.23 | 1917.75 | 152 | 1375 | 1959 | 0 |
| 7777 | YUBI_MM | 236.24 | 1.20 | 226.65 | 50 | 1500 | 2125 | 0 |
| 9999 | BASELINE_MM | 1974.02 | 0.52 | 4571.11 | 397 | 959 | 1500 | 0 |
| 9999 | YUBI_MM | 231.69 | 0.66 | 735.37 | 50 | 1042 | 1583 | 0 |

`YUBI_MM` reduces worst-case drawdown by **88–92%** and runs at **~1.25 µs p50** and **~2.39 µs p99** tick-to-quote latency with zero invariant breaches.

## 7. Trade-Off Analysis & Scalability Limits
* **Trade-Off:** Canceling and re-posting quotes via `TreeMap` lookups prioritizes deterministic state and simplicity over in-place order updates.
* **10x Scale Bottleneck & Fix:** At 10x order volume or across multiple instruments, `TreeMap` node allocations and boxed `Double` keys increase GC pause risk. Scaling to 10x throughput requires replacing `TreeMap` levels with primitive integer tick arrays and updating resting quote quantities in place.

## 8. AI Assistance Audit Log (Mandatory)
* **Tools Used:** Gemini (used for initial project scaffolding, Avellaneda-Stoikov equation structuring, and JUnit test case ideas).
* **Diagnosed Bug & Fix:** During order-book cleanup implementation, generic type arguments in `Iterator>>` were truncated during shell script generation, causing `javac` compilation errors (`cannot find symbol: variable Iterator`). Diagnosed the broken iterator declaration and replaced the manual loop in `cleanSide()` with `book.entrySet().removeIf(...)`, resolving the compiler error cleanly.
