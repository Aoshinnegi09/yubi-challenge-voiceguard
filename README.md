# VoiceGuard

**Safety and invariant auditing for autonomous loan-collection voice agents** (Yubi, Problem 4).

Lenders increasingly use AI voice agents to call borrowers about overdue loans. Done wrong, those agents can break RBI conduct rules: threats, false statements, out-of-hours calls, debt talk before identity is verified, ignored opt-outs. VoiceGuard audits every call and gives it one explainable verdict: **PASS**, **HUMAN_REVIEW** or **VIOLATION**.

## Design guarantees

- **No model can clear a violation.** Versioned rules decide clear breaches. A learned classifier and an LLM-style judge can only escalate a call (to review), never lower a verdict.
- **Exactly one verdict per call per policy version**, including duplicate deliveries, concurrent submissions and crash recovery.
- **Tamper-evident audit trail.** A SHA-256 hash-chained log with group-commit fsync; torn writes and edits are detected at start-up.
- **Failures never look like a pass.** A judge timeout or error produces HUMAN_REVIEW.
- **Privacy by construction.** Identifiers are masked before anything is logged or sent to the judge.
- **Reproducible policy changes.** A policy or training corpus edited without a version bump is refused. Past audits can be replayed under a new policy.

## Quick start

The only requirement is Docker. This builds the image, runs the 88 tests, audits 2,000 sample calls (plus 100 duplicate deliveries), verifies the audit log, evaluates on all four data sets, then exits (about 2 minutes after the build):

    docker build -t voiceguard . && docker run --rm voiceguard

Without Docker, with `make` and JDK 21 (no network, no API key, no third-party libraries):

    make run       # compile, 88 tests, audit 2,000 sample calls, verify the audit chain

Start the API and reviewer page on http://127.0.0.1:8080:

    make serve
    # or in Docker: docker run --rm -p 127.0.0.1:8080:8080 voiceguard serve

CI (GitHub Actions) runs `make run` on a JDK runner and, separately, the Docker one-command path and a service smoke test on a runner with only Docker: https://github.com/Aoshinnegi09/yubi-challenge-voiceguard/actions

## How it works

    POST /calls -> validate + mask -> claim call_id -> fsync ACCEPT -> bounded queue
      -> workers: rule engine (100% of calls) + learned layer (agent turns, can only add HUMAN_REVIEW) -> router
      -> judge (flagged or sampled) -> strict validation -> fsync VERDICT -> circuit breaker, metrics, review queue

| Component (`src/voiceguard`) | Role |
|---|---|
| Call, Masker, Json, Text | validation, PII masking, parsing, text normalisation |
| Policy, RuleEngine, `policy/*.yaml` | versioned, source-labelled rules (RBI or internal) |
| LexicalClassifier, `model/agent-lines.tsv` | learned layer for THREAT and FALSE_STMT; corpus pinned by digest in the policy |
| Judge, JudgeClient, Auditor | stub judge, output guard, routing |
| Journal, Pipeline | hash-chained log, idempotent bounded workers, replay |
| Breaker, Stats | per-agent quarantine, Wilson confidence interval |
| RedTeam, Attacker, Gen | scripted and adaptive attacks, synthetic data |
| SealedGen, Sealed2Gen, SealedLock, Sealed2Lock, HeldOutLock | test sets and locks that make edits to test data or the frozen detector visible |
| Server, Dashboard, Main | API, reviewer page, CLI |

The reviewer page (no JavaScript, refreshes every 15 s) shows outcomes, violations by rule, a missed-violation interval, latency, quarantine alerts and quoted cases. Verdicts use shape and word, not colour alone. Screenshots: `docs/dashboard-dark.png`, `docs/dashboard-light.png`.

## Evaluation: read this before judging the numbers

All data is synthetic, the judge is a stub, and one author wrote the rules and every phrase set. Four data sets are used differently (full tables in `docs/results.md`):

| Data set | Status |
|---|---|
| Development (seed 111) | The rules and the learned layer's training corpus were written against it. |
| Held-out (seed 777) | **Not independent.** Rules were tuned after reading its failures. |
| First sealed (seed 2468) | A clean test of policies 2027.3 and 2027.4. Its results were then used to write 2027.5, so it is **development data for 2027.5**. |
| Second sealed (seed 1357) | Written after policy 2027.5 and the detector were frozen (digests recorded before the generator existed), evaluated once, nothing tuned afterwards. `data/sealed-2.lock` pins the data and the detector, and `Sealed2Test` fails if either changes. **The only out-of-sample result for 2027.5.** |

Second sealed set, 5,000 calls (1,250 violating, 3,750 clean):

| | 2027.4 | 2027.5 |
|---|---|---|
| Clean calls given a VIOLATION | 51.1% (1,917) | **0.8%** (30) |
| IDENTIFY precision / recall | 0.051 / 1.000 | 0.758 / 0.895 |
| Clean calls sent to human review | 9.1% | 52.3% |
| Violating calls that ended PASS | 3.5% | 2.7% |
| Violations whose own rule raised nothing | 8.8% | 6.8% |
| THREAT caught, VIOLATION / including review | 0% / 80.8% | 7.9% / 84.1% |
| FALSE_STMT caught, VIOLATION / including review | 0% / 89.0% | 8.7% / 89.0% |
| In-call opt-outs flagged (67 calls) | 0 | 20 |

**What this shows.**
- The false-violation problem is fixed on data the fix never saw: IDENTIFY went from wrongly condemning about half of all clean calls to 0.8%.
- **It was converted into review work, not removed.** 52.3% of clean calls now go to a person, which is not workable at 100,000 calls a day. About 42% of clean calls open with an introduction form no pattern lists (6 of the 14 forms in this set were written to be unfamiliar); the lender is named, so they go to review. Another 13% are verification questions that say "account number", and the learned layer flags some greetings and plain reassurance as threats.
- Most new-wording in-call opt-outs (47 of 67) are still missed: a phrase list does not generalise to wording nobody wrote down.
- 14 IDENTIFY violations that name the lender but not the agent are now reviews, not violations. 30 clean calls still get a false IDENTIFY violation, caused by a filler word dropped inside the lender name or the introduction.
- The 3 TIME_PREF "false positives" are label errors in the generator (an out-of-hours call with an overnight avoid window really breaks both rules). They were left as written, because editing the set after reading results would unseal it.
- An adaptive black-box attacker still escapes on 6 of 7 seed violations within 300 queries (`docs/attack.md`). Contractions are no longer its best edit; paraphrase and reported speech now are. The 55 scripted mutations (`make redteam`) do not escape.

**Next (policy 2027.6 and a third sealed set):** detect introductions relative to the lender name instead of by fixed phrases, treat "account number" as ordinary verification wording, retrain the classifier with greetings and reassurance as negatives (this needs a versioned corpus), and replace the opt-out phrase list with a scored model.

## Commands

    make run           # compile, 88 tests, sample audit, verify the audit chain
    make eval          # per-rule precision/recall on all four data sets -> docs/results.md
    make calibrate     # learned-layer thresholds from cross-validation on the training corpus only
    make redteam       # 55 scripted mutation attacks -> docs/redteam.md
    make attack        # adaptive black-box attacker against 2027.3, 2027.4 and 2027.5 -> docs/attack.md
    make load          # 100,000-call saturation test -> docs/benchmark.md
    make latency       # open-loop latency at 1.2, 12 and 120 calls/s -> docs/latency.md (about 7 minutes)
    make replay        # audit the sample under 2027.2, then replay it under 2027.3
    make serve         # API and reviewer page on http://127.0.0.1:8080
    make docker-check  # clean build, service start, health wait, smoke test, timing (needs Docker)
    make submission-check  # word count and leftover placeholders in SUBMISSION.md
    make heldout-lock  # re-record data/heldout.lock after a deliberate held-out change
    make sealed-lock   # re-record data/sealed.lock (shows in the diff)
    make sealed2-lock  # re-record data/sealed-2.lock; afterwards the second set is no longer sealed for that detector

Load and latency were measured on 2 CPUs under policy 2027.4. Re-runs on 1 CPU under 2027.5 are kept separately: `docs/benchmark-after-2027.5-1cpu-sandbox.md` and `docs/latency-after-2027.5-1cpu-sandbox.md`.

## API

| Method and path | Result |
|---|---|
| POST /calls | 202 accepted, 200 duplicate, 409 same id with new content, 400 invalid, 413 too large, 429 queue full |
| GET /verdicts/{id} | 200 verdict, 202 pending, 404 unknown |
| GET /review | HUMAN_REVIEW queue (first 100) |
| GET /metrics | counts, rule violations, Wilson interval, p95, quarantine list |
| GET /health | 200 or 503 |
| POST /agents/{version}/release | lift quarantine |
| GET / | reviewer page |

There is **no authentication**: keep it on localhost. Quarantine is reported, not enforced; the dialler must act on it. Settings: `VG_POLICY`, `VG_LOG`, `VG_SAMPLE_RATE`, `VG_HOST`, `VG_PORT`.

    make run && head -1 run/sample-calls.jsonl > run/one.json
    make serve &
    curl -s -XPOST --data-binary @run/one.json localhost:8080/calls
    curl -s localhost:8080/metrics

(Run `make run` before `make serve`: each build clears `out/`, and `run/` is rewritten.)

## Operations and debugging

    java -cp out/main voiceguard.Main verify run/audit.log [expected-head]
    grep -c '"type":"VERDICT"' run/audit.log
    curl -sf localhost:8080/health || echo unhealthy
    jcmd <pid> Thread.print
    jcmd <pid> JFR.start duration=60s filename=vg.jfr

- Rising `queue_depth` and 429s: compare `service_ms_p95` with `latency_ms_p95`. If only latency is high, it is queueing.
- `failures` above zero: stderr names the call id and exception class (never content). Those calls are re-audited on restart.
- Start-up says "hash mismatch": the log was edited or damaged. Keep a copy; do not delete lines.
- Profile with JFR before changing worker counts.

## Limitations and gaps against the brief

- **Not implemented:** Spring Boot, Maven (and pinned plugins), JUnit 5, jqwik, JaCoCo, PostgreSQL with migrations and query plans, Redis, Docker Compose, a real LLM provider, an audio demo, structured JSON logging, and human resolution of review items. The build runs on a bare JDK 21 with a small custom test runner.
- **Storage:** a single append-only file replaces PostgreSQL/H2 because no database driver was available. It gives durability, idempotency across restarts and tamper evidence, but it is single-node, unqueryable and held fully in memory.
- **Detection:** see the evaluation above. Review load is high and new-wording threats, false statements and opt-outs are still partly missed.
- **No authentication** on the API.

More: `docs/rules.md` (rule sources), `docs/design.md`, `docs/defence.md`, `docs/latency.md`, `docs/attack.md`, `AI_LOG.md`.
