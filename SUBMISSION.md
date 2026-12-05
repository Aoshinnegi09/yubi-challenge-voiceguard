**Submission Header:** Problem 4 – AI Voice Agent Safety & Invariant Verification (VoiceGuard)

**Candidate Name:** Aoshin Negi

**Institution & Roll Identifier:** VIT AP University, Amaravati, Andhra Pradesh | 23BCE8324

**GitHub Repository Link:** https://github.com/Aoshinnegi09/yubi-challenge-voiceguard

**Target Commit Hash:** e76dbec3c81261ac7cea241ec8d53618d1ec050c

## 1. Problem Definition
About 100,000 collection calls a day (1.2 a second) each need one auditable verdict: PASS, HUMAN_REVIEW or VIOLATION. Threats, false statements, out-of-hours calls, premature debt talk and ignored opt-outs must be caught; no model may clear them, and a failure must never look like a pass.

## 2. Solution Approach with usecase
1. The dialler posts each call to `POST /calls`. Identifiers are masked; the call is acknowledged once durably logged.
2. Versioned rules check it. A violation is final; uncertain wording goes to human review.
3. A learned classifier scores agent turns no phrase matched for threats and false statements; a high score means review, never VIOLATION.
4. Flagged calls and 5% of passing calls go to a judge that can only tighten a verdict.
5. A reviewer reads each case with its quoted line (recording decisions is not built).

Trade-off: regex is explainable but brittle; sending uncertainty to review is safe but costs reviewer time.

## 3. User Interface Design wherever applicable
Server-rendered reviewer page (no JavaScript): outcomes, violations by rule, a missed-violation interval, latency, alerts and quoted cases; verdicts use symbol and word, not colour alone.

## 4. System Architecture & Technical Approach
Formulation: V(call, policy) is the strictest of rule, classifier and judge findings (PASS < HUMAN_REVIEW < VIOLATION); a maximum only tightens, so no model can clear a violation.

Structures and why: an idempotent claim map (retries get no second verdict); a SHA-256 hash-chained log with group-commit fsync (tamper evidence); a Wilson interval (valid at zero misses); logistic regression over hashed words and character n-grams (tolerates misspellings), trained deterministically on 1,196 labelled lines whose digest the policy pins.

Runtime: no third-party libraries; a log file replaces the database. Images pinned by digest; `docker run` tests, audits a sample, evaluates and exits.

## 5. Invariants, Concurrency & Edge Conditions
Tested invariants (88 tests):
- One verdict per call per policy version under concurrency; conflicting re-delivery rejected.
- Judge and classifier cannot clear a violation; judge failure never yields a pass.
- Tampering and torn writes are detected; policy or corpus edits without a version bump are refused; sealed data and the frozen detector must match their lock files.

Edge cases: 19:00 boundary, three time zones with daylight saving, midnight windows, obfuscated or split wording, denials, contractions. Adversarial: 55 scripted mutations (none escape); an adaptive attacker still escapes for 6 of 7 seeds in 300 queries, now by paraphrase or reported speech.

## 6. Empirical Benchmarks & Performance Metrics
Environment: Java 21, stub judge, 5,000 synthetic calls per set. Held-out and first-sealed figures are not independent (policy 2027.5 was written after reading them). The second sealed set was written after 2027.5 was frozen, locked, and evaluated once (2027.4 → 2027.5):
- Clean calls given a false VIOLATION: 51.1% → 0.8% (IDENTIFY precision 0.05 → 0.76).
- **Clean calls sent to human review: 9.1% → 52.3%.** The IDENTIFY fix moved cost to review: 42% of clean calls open with an unlisted introduction form, 13% say "account number", and the classifier flags some greetings. Not workable at 100,000 calls a day.
- Violating calls ending PASS: 3.5% → 2.7%; THREAT caught incl. review 80.8% → 84.1%.
- New-wording in-call opt-outs: 20 of 67 flagged (0 before).

Next: 2027.6 and a third sealed set.

Latency, arrival to verdict p50/p95/p99 (2 CPUs, 2027.4): 4.9/10.0/19.8 ms at 1.2 calls/s. On 1 CPU, 2027.5: 4.8/15.3/22.2 ms. Saturation, 1 CPU: 869 calls/s (2027.4: 1,016).

## 7. Trade-Off Analysis & Scalability Limits
Trade-offs: in-memory state is fast but limits size and slows restart; one process and log keep the hash chain ordered but cap throughput at one disk.

At 10x (12 calls/s) state, not throughput, limits: claim-map memory, restart replay, single-disk fsync, one process as single point of failure. Remedy: PostgreSQL keyed by (call id, policy version), Kafka ingest, rate-limited judge workers, anchored log heads.

## 8. AI Assistance Audit Log (Mandatory)
Tools (Anthropic): Claude Haiku 5.5 and Sonnet 5.5 (design review, drafts of code, tests, docs; policy 2027.5 and the second sealed set); Claude Opus 5.5 (Docker/CI fix, classifier, first sealed set, attacker, latency test). Every change was compiled and tested. Log: AI_LOG.md.

Flaws in AI-generated output:
1. PAN masking rewrote "Pay today 5000 I will hurt you" as "Pay [PAN] will hurt you", deleting the threat. Fix: stricter patterns, regression test.
2. The image's default command was a never-exiting server, so `docker run` would hang. Fix: it evaluates and exits.
3. The IDENTIFY "fix" only moved the problem into review (52%); a second sealed set exposed it.
