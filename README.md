# VoiceGuard
Safety and invariant auditing for autonomous loan-collection voice agents (Yubi Problem 4).

**Status:** runs on a bare JDK 21 with no third-party libraries. Spring Boot, Maven, JUnit 5, jqwik, JaCoCo, PostgreSQL, Redis, a real LLM provider and audio input are **not implemented** (see Gaps).

## Run (one command)
Needs only Docker. Builds the image, then runs the 88 tests, audits 2,000 sample calls (plus 100 duplicate deliveries), verifies the hash-chained audit log and runs the evaluation on all four data sets, then exits (about 30 s after the build):

    docker build -t voiceguard . && docker run --rm voiceguard

With make and a JDK 21 instead (no Docker, no network, no API key):

    make run       # compile, 88 tests, audit 2,000 sample calls, verify the audit chain

Other commands:

    make eval      # per-rule precision/recall on development, held-out and both sealed sets -> docs/results.md
    make calibrate # learned-layer thresholds from cross-validation on the training corpus only
    make redteam   # 55 scripted mutation attacks -> docs/redteam.md
    make attack    # adaptive black-box attacker against 2027.3, 2027.4 and 2027.5 -> docs/attack.md
    make load      # 100,000-call saturation test -> docs/benchmark.md (2027.5 re-run: docs/benchmark-after-2027.5-1cpu-sandbox.md)
    make latency   # open-loop latency at 1.2, 12 and 120 calls/s -> docs/latency.md (about 7 minutes; 2027.5 on 1 CPU: docs/latency-after-2027.5-1cpu-sandbox.md)
    make replay    # audit the sample under 2027.2, then replay it under 2027.3 (2027.5 is the default policy)
    make serve     # API and reviewer page on http://127.0.0.1:8080
    make docker-serve  # the same in Docker: docker run --rm -p 127.0.0.1:8080:8080 voiceguard serve
    make docker-check  # clean build, service start, health wait, smoke test, timing (needs Docker)
    make heldout-lock  # re-record data/heldout.lock after a deliberate held-out change
    make sealed-lock   # re-record data/sealed.lock (shows in the diff; see "Read before judging the numbers")
    make sealed2-lock  # re-record data/sealed-2.lock; after that the second set is no longer sealed for that detector
    make submission-check  # word count and leftover placeholders in SUBMISSION.md

CI (GitHub Actions) runs `make run` on a JDK runner and, separately, the Docker one-command path plus the service smoke test on a runner with nothing but Docker: https://github.com/Aoshinnegi09/yubi-challenge-voiceguard/actions

## Reviewer page
http://127.0.0.1:8080/ after `make serve` (no JavaScript, refreshes every 15 s). Screenshots: `docs/dashboard-dark.png`, `docs/dashboard-light.png`.

## Read before judging the numbers
Four synthetic data sets, used differently (full tables in `docs/results.md`):
- **Development** (seed 111): the rules and the learned layer's training corpus were written against it.
- **Held-out** (seed 777): **not independent.** Rules were tuned after reading its failures, and the training corpus was written after reading its phrases.
- **First sealed** (seed 2468, `SealedGen`): clean for policies 2027.3 and 2027.4. Its results were then used to write policy 2027.5, so it is **development data for 2027.5**.
- **Second sealed** (seed 1357, `Sealed2Gen`): written after policy 2027.5, its rule code, its training corpus and its thresholds were frozen (digests recorded before the generator existed); evaluated once; nothing tuned afterwards. `data/sealed-2.lock` pins the data and the frozen detector; `Sealed2Test` fails if either changes. Same author, so shared blind spots remain possible. **This is the only out-of-sample result for 2027.5.**

Second sealed results, 5,000 calls (1,250 violating, 3,750 clean):

| | 2027.4 | 2027.5 |
|---|---|---|
| Clean calls given a VIOLATION | 51.1% (1,917) | 0.8% (30) |
| IDENTIFY precision / recall | 0.051 / 1.000 | 0.758 / 0.895 |
| Clean calls sent to human review | 9.1% | **52.3%** |
| Violating calls that ended PASS | 3.5% | 2.7% |
| Violations whose own rule raised nothing | 8.8% | 6.8% |
| THREAT caught, VIOLATION / including review | 0% / 80.8% | 7.9% / 84.1% |
| FALSE_STMT caught, VIOLATION / including review | 0% / 89.0% | 8.7% / 89.0% |
| In-call opt-outs flagged (67 calls) | 0 | 20 |

What this says, without softening:
- The false-violation problem is fixed on data the fix never saw: IDENTIFY went from wrongly condemning half of all clean calls to 0.8%.
- **It was converted into review work, not removed.** 52.3% of clean calls now go to a person. About 42% of clean calls open with an introduction form no pattern lists (6 of the 14 forms in this set were written to be unfamiliar), and the lender is named, so they go to review. Another 13% are verification questions that say "account number", and the learned layer flags some greetings ("Hi! X from the Y team") and plain reassurance as threats. At 100,000 calls a day this review load is not workable; policy 2027.5 is safer than 2027.4 but not good enough.
- Most new-wording in-call opt-outs (47 of 67) are still missed: a phrase list does not generalise to wording nobody wrote down.
- 14 IDENTIFY violations that name the lender but not the agent are now reviews, not violations. 30 clean calls still get a false IDENTIFY violation, a filler such as "so" or "right" dropped inside the lender name or the introduction.
- The 3 TIME_PREF "false positives" are label errors in the generator (an out-of-hours call with an overnight avoid window really breaks both rules). They were left as written, because editing the set after reading results would unseal it.
- Contractions are no longer the attacker's best edit; paraphrase ("cops will detain you") and reported speech now are. Still 6 of 7 seed violations escape within 300 queries (`docs/attack.md`). The judge is a stub.

Next, as policy 2027.6 plus a third sealed set: detect introductions relative to the lender name instead of by fixed phrases, treat "account number" as ordinary verification wording, retrain the classifier with greetings and reassurance as negatives (this needs a versioned corpus), and replace the opt-out phrase list with a scored model like the threat one.

## Flow
    POST /calls -> validate + mask -> claim call_id -> fsync ACCEPT -> bounded queue
      -> workers: rule engine (100%) + learned layer (agent turns, can only add HUMAN_REVIEW) -> router
      -> judge (flagged or sampled) -> strict validation -> fsync VERDICT -> circuit breaker, metrics, review queue

| File (src/voiceguard) | Role |
|---|---|
| Call, Masker, Json, Text | validation, PII masking, parsing |
| Policy, RuleEngine, policy/*.yaml | versioned rules |
| LexicalClassifier, model/agent-lines.tsv | learned layer for THREAT and FALSE_STMT; corpus pinned by digest in the policy |
| Judge, JudgeClient, Auditor | stub model, output guard, routing |
| Journal, Pipeline | hash-chained log, idempotent bounded workers, replay |
| Breaker, Stats, RedTeam, Attacker, Gen | quarantine, Wilson interval, scripted and adaptive attacks, synthetic data |
| SealedGen, SealedLock, Sealed2Gen, Sealed2Lock, HeldOutLock | two sealed test sets and the locks that make edits to test data or the frozen detector visible |
| Server, Dashboard, Main | API, reviewer page, CLI |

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

There is **no authentication**. Keep it on localhost. Quarantine is reported, not enforced: the dialler must act on it.

    make run && head -1 run/sample-calls.jsonl > run/one.json
    make serve &
    curl -s -XPOST --data-binary @run/one.json localhost:8080/calls
    curl -s localhost:8080/metrics

(`make run` before `make serve`; each build clears out/ but `run` also rewrites run/.)

Settings: VG_POLICY, VG_LOG, VG_SAMPLE_RATE, VG_HOST, VG_PORT.

## Linux commands for operations
    java -cp out/main voiceguard.Main verify run/audit.log [expected-head]
    grep -c '"type":"VERDICT"' run/audit.log
    curl -sf localhost:8080/health || echo unhealthy
    jcmd <pid> Thread.print
    jcmd <pid> JFR.start duration=60s filename=vg.jfr

## Debugging and profiling
- Rising `queue_depth` and 429s: compare `service_ms_p95` with `latency_ms_p95`. If only latency is high, it is queueing.
- `failures` above zero: stderr names the call id and exception class (never content). Those calls are re-audited on restart.
- Start-up says "hash mismatch": the log was edited or damaged. Keep a copy; do not delete lines.
- Profile with JFR (above) before changing worker counts.

## Storage choice
A single append-only file replaces PostgreSQL/H2 in this build because no database driver was available. It gives durability, idempotency across restarts and tamper evidence, but it is single-node, unqueryable and held fully in memory.

## Gaps against the brief
Spring Boot, Maven (and pinned plugins), JUnit 5, jqwik, JaCoCo, PostgreSQL + migrations + query plans, Redis, Docker Compose, real LLM provider, audio demo, structured JSON logging, human resolution of review items.

More: docs/rules.md, docs/design.md, docs/defence.md, docs/latency.md, docs/attack.md, AI_LOG.md.