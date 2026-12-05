# Load test (STUB judge; no real-LLM measurement exists)

Reproduce with `make load`. Environment: 2 CPUs, Java 21.0.13.1+2-1-24.04.1-Ubuntu, max heap 2048 MB, fsync on, journal on the container's local disk.
Data: 100000 synthetic calls (seed 555), 64 submitter threads, 2 audit workers, queue capacity 1000, 5% sampling.
One run; expect variation between runs and machines.

| Metric | Value |
|---|---|
| Elapsed (parse, mask, accept, audit) | 81.3 s |
| Throughput | 1230 calls/s |
| Accept-to-verdict latency p50 / p95 / p99 | 783.4 / 983.3 / 1210.5 ms |
| Audit service time (rules, stub, verdict fsync) p50 / p95 / p99 | 1.35 / 2.89 / 5.28 ms |
| Heap before pipeline (test data) / peak heap pool sum | 85 / 419 MB |
| Journal size | 144 MB |
| Calls sent to judge | 5033 (5.0%) |

Latency is measured under a saturating closed-loop load, so it includes queueing.

## Estimated real-LLM cost (ESTIMATE, not measured)
Assumptions: 4 characters per token, 400 prompt-overhead tokens, 594 input and 150 output tokens per judged call,
placeholder prices of $1.00 and $5.00 per million input/output tokens (replace with a vendor's actual prices).
Result: $6.76 for 100000 calls.

Restart recovery of 100000 audited calls (verify chain and rebuild state): 16.9 s

Comparison on the same machine and data: policy 2027.3 (rules only, no learned layer) ran at 1,375 calls/s with audit service time p50 1.21 ms, so the learned layer costs about 10% of saturation throughput. The earlier figure of 2,149 calls/s came from a different machine and policy 2027.2 and is not comparable. For latency at realistic arrival rates see docs/latency.md.
