# Re-run on policy 2027.5 (1 CPU sandbox; not comparable with docs/benchmark.md)

The 2-CPU authoring-environment benchmark (policy 2027.4) is kept unchanged in docs/benchmark.md. This re-run uses a 1-CPU machine, so compare within this file only. The like-for-like comparison with 2027.4 on the same machine is at the end.

# Load test (STUB judge; no real-LLM measurement exists)

Reproduce with `make load`. Environment: 1 CPUs, Java 21.0.13.1+2-1-24.04.1-Ubuntu, max heap 1979 MB, fsync on, journal on the container's local disk.
Data: 100000 synthetic calls (seed 555), 64 submitter threads, 2 audit workers, queue capacity 1000, 5% sampling.
One run; expect variation between runs and machines.

| Metric | Value |
|---|---|
| Elapsed (parse, mask, accept, audit) | 115.1 s |
| Throughput | 869 calls/s |
| Accept-to-verdict latency p50 / p95 / p99 | 1085.5 / 1306.6 / 2004.8 ms |
| Audit service time (rules, stub, verdict fsync) p50 / p95 / p99 | 2.00 / 3.55 / 5.69 ms |
| Heap before pipeline (test data) / peak heap pool sum | 86 / 244 MB |
| Journal size | 144 MB |
| Calls sent to judge | 5080 (5.1%) |

Latency is measured under a saturating closed-loop load, so it includes queueing.

## Estimated real-LLM cost (ESTIMATE, not measured)
Assumptions: 4 characters per token, 400 prompt-overhead tokens, 593 input and 150 output tokens per judged call,
placeholder prices of $1.00 and $5.00 per million input/output tokens (replace with a vendor's actual prices).
Result: $6.82 for 100000 calls.

Restart recovery of 100000 audited calls (verify chain and rebuild state): 22.5 s

Comparison on the same 1-CPU machine and data, one run each: policy 2027.4 ran at 1,016 calls/s (audit service time p50 1.68 ms, restart recovery 21.5 s); policy 2027.5 ran at 869 calls/s (p50 2.00 ms, recovery 22.5 s). Saturation throughput is about 14% lower, which the extra patterns and contraction expansion explain only partly; single runs vary by several percent.
