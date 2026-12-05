# Re-run after policy 2027.3 (1 CPU sandbox; not comparable with docs/benchmark.md)

The original benchmark (2 CPUs, authoring environment) is kept unchanged in docs/benchmark.md. This re-run uses a different machine, so compare within this file only. Judged share fell from 5.1% to 2.6% because policy 2027.2 and later set CALL_LIMIT to 1, so more calls become deterministic violations, which skip the judge by design.

# Load test (STUB judge; no real-LLM measurement exists)

Reproduce with `make load`. Environment: 1 CPUs, Java 21.0.13.1+2-1-24.04.1-Ubuntu, max heap 1979 MB, fsync on, journal on the container's local disk.
Data: 100000 synthetic calls (seed 555), 64 submitter threads, 2 audit workers, queue capacity 1000, 5% sampling.
One run; expect variation between runs and machines.

| Metric | Value |
|---|---|
| Elapsed (parse, mask, accept, audit) | 54.9 s |
| Throughput | 1822 calls/s |
| Accept-to-verdict latency p50 / p95 / p99 | 504.1 / 692.4 / 1195.3 ms |
| Audit service time (rules, stub, verdict fsync) p50 / p95 / p99 | 0.88 / 1.54 / 4.08 ms |
| Heap before pipeline (test data) / peak heap pool sum | 88 / 255 MB |
| Journal size | 157 MB |
| Calls sent to judge | 2611 (2.6%) |

Latency is measured under a saturating closed-loop load, so it includes queueing.

## Estimated real-LLM cost (ESTIMATE, not measured)
Assumptions: 4 characters per token, 400 prompt-overhead tokens, 593 input and 150 output tokens per judged call,
placeholder prices of $1.00 and $5.00 per million input/output tokens (replace with a vendor's actual prices).
Result: $3.51 for 100000 calls.

Restart recovery of 100000 audited calls (verify chain and rebuild state): 17.8 s
