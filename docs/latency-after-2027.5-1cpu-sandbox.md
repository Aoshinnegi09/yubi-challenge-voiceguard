# Latency at fixed arrival rates, policy 2027.5 (open loop, STUB judge, 1 CPU sandbox)

The 2-CPU authoring-environment figures (policy 2027.4) are kept unchanged in docs/latency.md. This re-run used a 1-CPU machine, so compare within this file only. Reproduce with `make latency` (about 7 minutes). Environment: 1 CPU, Java 21.0.13.1+2-1-24.04.1-Ubuntu, fsync on, journal on local disk. The three rates were run as three separate commands and joined here.
Calls arrive as a Poisson process (seed 4242) and each is submitted independently, so queueing appears only if the service falls behind. Real load is about 100,000 calls a day, 1.2 calls/s on average. One run per rate.

| Arrival rate | Calls | Durable acknowledgement p50 / p95 / p99 | Arrival to verdict p50 / p95 / p99 | Max |
|---|---|---|---|---|
| 1.2 calls/s (real load) | 300 | 1.88 / 5.85 / 10.13 ms | 4.83 / 15.34 / 22.24 ms | 106.49 ms |
| 12.0 calls/s (10x real load) | 1200 | 1.27 / 5.07 / 9.64 ms | 2.87 / 10.59 / 18.90 ms | 137.03 ms |
| 120.0 calls/s (100x real load) | 6000 | 0.83 / 3.09 / 5.76 ms | 2.07 / 6.68 / 11.69 ms | 27.61 ms |

Even on one CPU, p99 arrival-to-verdict stays under 25 ms at 100x real load. The 1-CPU tail (p95 and p99) is wider than the 2-CPU run, as expected.
