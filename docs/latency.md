# Latency at fixed arrival rates (open loop, STUB judge)

Reproduce with `make latency` (about 7 minutes). Environment: 2 CPUs, Java 21.0.13.1+2-1-24.04.1-Ubuntu, fsync on, journal on local disk, policy 2027.4.
Calls arrive as a Poisson process (seed 4242) and each is submitted independently, so queueing appears only if the
service falls behind. Real load is about 100,000 calls a day, 1.2 calls/s on average. One run per rate.

| Arrival rate | Calls | Durable acknowledgement p50 / p95 / p99 | Arrival to verdict p50 / p95 / p99 | Max |
|---|---|---|---|---|
| 1.2 calls/s (real load) | 300 | 2.22 / 4.88 / 7.20 ms | 4.94 / 10.01 / 19.82 ms | 69.75 ms |
| 12.0 calls/s (10x real load) | 1200 | 1.55 / 2.31 / 4.85 ms | 3.23 / 5.59 / 7.95 ms | 16.69 ms |
| 120.0 calls/s (100x real load) | 6000 | 1.07 / 2.32 / 5.23 ms | 2.44 / 4.81 / 8.19 ms | 16.99 ms |

Acknowledgement = parse, mask, claim, fsync ACCEPT. Verdict = acknowledgement + queue + rules + model + (sampled) stub judge + fsync VERDICT.
The saturation figures in docs/benchmark.md measure maximum throughput; their latency is mostly queueing.
