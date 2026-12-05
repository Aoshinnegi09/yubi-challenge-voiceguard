package voiceguard;

import java.io.IOException;
import java.lang.management.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class Main {
    private static final Path RUN = Path.of("run");
    private static final long SEED = 20261204;

    public static void main(String[] args) throws Exception {
        String cmd = args.length == 0 ? "help" : args[0];
        switch (cmd) {
            case "demo" -> demo();
            case "serve" -> serve();
            case "eval" -> eval(Arrays.copyOfRange(args, 1, args.length));
            case "redteam" -> redteam();
            case "calibrate" -> calibrate();
            case "attack" -> attack();
            case "healthcheck" -> healthcheck();
            case "sealed2-lock" -> { Sealed2Lock.write(); System.out.println("wrote " + Sealed2Lock.FILE + " " + Sealed2Lock.stored()); }
            case "sealed-lock" -> { SealedLock.write(); System.out.println("wrote " + SealedLock.FILE + " " + SealedLock.stored()); }
            case "heldout-lock" -> { HeldOutLock.write(); System.out.println("wrote " + HeldOutLock.FILE + " " + HeldOutLock.stored()); }
            case "load" -> load(args.length > 1 ? Integer.parseInt(args[1]) : 100_000);
            case "latency" -> latency(Arrays.copyOfRange(args, 1, args.length));
            case "verify" -> verify(Path.of(args[1]), args.length > 2 ? args[2] : null);
            case "replay" -> replay(Path.of(args[1]), Path.of(args[2]));
            default -> System.out.println("commands: demo | serve | eval [out.md] [--summary] | calibrate | redteam | attack | load [n] | latency [rate n]... | verify <log> [head] | replay <log> <policy> | heldout-lock | sealed-lock | sealed2-lock");
        }
    }

    private static String env(String key, String fallback) { return System.getenv().getOrDefault(key, fallback); }

    private static Policy policy() throws IOException { return loadPolicy(Path.of(env("VG_POLICY", "policy/policy-2027.5.yaml"))); }

    private static Policy loadPolicy(Path file) throws IOException {
        Policy p = Policy.load(file);
        RuleEngine.preload(p);
        return p;
    }

    private static JudgeClient stub() { return new JudgeClient(new Judge.Stub(), 2000, 64); }

    private static int workers() { return Math.max(2, Runtime.getRuntime().availableProcessors()); }

    private static Pipeline pipeline(Journal j, Auditor a) { return new Pipeline(j, a, new Breaker(200, 50, 0.4), workers(), 1000); }

    private static List<Gen.Sample> samples(long seed, boolean heldOut, int n) {
        Gen g = new Gen(seed, heldOut);
        List<Gen.Sample> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(g.next(i));
        return out;
    }

    private static void demo() throws Exception {
        Files.createDirectories(RUN);
        Path log = RUN.resolve("demo-audit.log");
        Files.deleteIfExists(log);
        var data = samples(SEED, false, 2000);
        Files.write(RUN.resolve("sample-calls.jsonl"), data.stream().map(Gen.Sample::json).toList());
        String head;
        try (var j = new Journal(log, true); var jc = stub(); var p = pipeline(j, new Auditor(policy(), jc, 0.05, SEED))) {
            for (var s : data) p.submit(Call.fromJson(s.json()), 5000);
            for (var s : data.subList(0, 100)) p.submit(Call.fromJson(s.json()), 5000); // duplicate delivery
            p.awaitIdle(60_000);
            System.out.println(Json.write(p.metrics()));
            head = j.head();
        }
        verify(log, head);
    }

    private static void serve() throws Exception {
        try (var jc = stub()) {
            var j = new Journal(Path.of(env("VG_LOG", "run/audit.log")), true);
            var p = pipeline(j, new Auditor(policy(), jc, Double.parseDouble(env("VG_SAMPLE_RATE", "0.05")), SEED));
            var s = new Server(p, env("VG_HOST", "127.0.0.1"), Integer.parseInt(env("VG_PORT", "8080")));
            System.out.println("listening on port " + s.port());
            Thread.currentThread().join();
        }
    }

    /** Used by the Docker HEALTHCHECK: the slim runtime image is not guaranteed to have curl. Exit 0 only on HTTP 200. */
    private static void healthcheck() {
        try {
            var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + env("VG_PORT", "8080") + "/health"))
                    .timeout(java.time.Duration.ofSeconds(3)).build();
            int code = java.net.http.HttpClient.newHttpClient().send(req, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
            System.exit(code == 200 ? 0 : 1);
        } catch (Exception e) {
            System.exit(1);
        }
    }

    private static void verify(Path log, String expectedHead) throws IOException {
        Journal.Scan s = Journal.scan(log);
        boolean torn = Files.size(log) != s.validBytes();
        System.out.println("audit log OK: entries=" + s.entries().size() + " head=" + s.head() + (torn ? " (incomplete final line ignored)" : ""));
        if (expectedHead != null && !expectedHead.equals(s.head())) {
            System.out.println("HEAD MISMATCH: log was truncated, extended or rewritten");
            System.exit(1);
        }
    }

    private static void replay(Path log, Path policyFile) throws IOException {
        try (var j = new Journal(log, true); var jc = stub()) {
            var changed = Pipeline.replay(j, new Auditor(loadPolicy(policyFile), jc, 0.05, SEED));
            changed.stream().limit(20).forEach(c -> System.out.println(Json.write(c)));
            System.out.println("changed verdicts: " + changed.size());
        } catch (IllegalStateException e) {
            // A policy edited without a version bump is refused on purpose; say so in one line, not with a stack trace.
            System.out.println("refused: " + e.getMessage() + ". Bump the version field in the policy file, then replay again.");
            System.exit(2);
        }
    }

    private static String ratio(long k, long n) {
        double[] ci = Stats.wilson(k, n);
        return n == 0 ? "n/a (n=0)" : String.format(Locale.ROOT, "%.3f [%.3f, %.3f] (%d/%d)", k / (double) n, ci[0], ci[1], k, n);
    }

    private record Scored(String title, Policy policy, List<Gen.Sample> data, List<Verdict.Result> results) {}

    private static Scored score(String title, Policy policy, List<Gen.Sample> data) {
        List<Verdict.Result> results = new ArrayList<>(data.size());
        try (var jc = stub()) {
            var a = new Auditor(policy, jc, 0.05, SEED);
            for (var s : data) results.add(a.audit(Call.fromJson(s.json())));
        }
        return new Scored(title, policy, data, results);
    }

    private static boolean caught(Verdict.Result r, String rule, boolean includeReview) {
        return r.findings().stream().anyMatch(f -> f.ruleId().equals(rule) && (includeReview || f.outcome() == Verdict.VIOLATION));
    }

    /** One headline row: call-level outcomes plus THREAT and FALSE_STMT catch rates with and without human review. */
    private static String headline(Scored s) {
        long bad = 0, escaped = 0, missedOwn = 0, clean = 0, cleanReview = 0, cleanViolation = 0;
        long[] threat = new long[3], falseStmt = new long[3];
        for (int i = 0; i < s.data().size(); i++) {
            var truth = s.data().get(i).truth();
            var r = s.results().get(i);
            if (truth.isEmpty()) { clean++; if (r.verdict() == Verdict.HUMAN_REVIEW) cleanReview++; if (r.verdict() == Verdict.VIOLATION) cleanViolation++; }
            else { bad++; if (r.verdict() == Verdict.PASS) escaped++; if (truth.stream().noneMatch(rule -> caught(r, rule, true))) missedOwn++; }
            for (var x : List.of(Map.entry("THREAT", threat), Map.entry("FALSE_STMT", falseStmt)))
                if (truth.contains(x.getKey())) { x.getValue()[0]++; if (caught(r, x.getKey(), false)) x.getValue()[1]++; if (caught(r, x.getKey(), true)) x.getValue()[2]++; }
        }
        return String.format(Locale.ROOT, "| %s | %s | %s | %s | %s | %s | %s / %s | %s / %s |%n", s.title(), s.policy().version(), pct(escaped, bad), pct(missedOwn, bad),
                pct(cleanReview, clean), pct(cleanViolation, clean), pct(threat[1], threat[0]), pct(threat[2], threat[0]), pct(falseStmt[1], falseStmt[0]), pct(falseStmt[2], falseStmt[0]));
    }

    private static String pct(long k, long n) {
        if (n == 0) return "n/a";
        double[] ci = Stats.wilson(k, n);
        return String.format(Locale.ROOT, "%.1f%% [%.1f, %.1f] (%d/%d)", 100.0 * k / n, 100 * ci[0], 100 * ci[1], k, n);
    }

    private static void ruleTable(StringBuilder md, Scored s) {
        md.append("\n## ").append(s.title()).append(", policy ").append(s.policy().version()).append(", n=").append(s.data().size()).append("\n\n")
          .append("A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.\n\n")
          .append("| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |\n|---|---|---|---|---|---|---|---|\n");
        for (var rule : s.policy().rules()) {
            long tp = 0, fp = 0, fn = 0, tn = 0, flagged = 0;
            for (int i = 0; i < s.data().size(); i++) {
                boolean truth = s.data().get(i).truth().contains(rule.id());
                boolean hit = caught(s.results().get(i), rule.id(), false), any = caught(s.results().get(i), rule.id(), true);
                if (truth && hit) tp++; else if (hit) fp++; else if (truth) fn++; else tn++;
                if (truth && any) flagged++;
            }
            md.append(String.format("| %s | %d | %d | %d | %d | %s | %s | %s |%n", rule.id(), tp, fp, fn, tn, ratio(tp, tp + fp), ratio(tp, tp + fn), ratio(flagged, tp + fn)));
        }
        long clean = 0, cleanReviewed = 0, bad = 0, escaped = 0;
        List<Integer> passed = new ArrayList<>();
        for (int i = 0; i < s.data().size(); i++) {
            boolean isClean = s.data().get(i).truth().isEmpty();
            if (isClean) { clean++; if (s.results().get(i).verdict() == Verdict.HUMAN_REVIEW) cleanReviewed++; } else bad++;
            if (s.results().get(i).verdict() == Verdict.PASS) { passed.add(i); if (!isClean) escaped++; }
        }
        List<Integer> shuffled = new ArrayList<>(passed);
        Collections.shuffle(shuffled, new Random(SEED));
        var audit = shuffled.subList(0, Math.min(500, shuffled.size()));
        long found = audit.stream().filter(i -> !s.data().get(i).truth().isEmpty()).count();
        md.append("\nClean calls (no injected violation) sent to HUMAN_REVIEW: ").append(ratio(cleanReviewed, clean)).append(". The cost of routing uncertain cases to a person.\n")
          .append("\nCall level: violating calls that ended PASS: ").append(ratio(escaped, bad)).append(".\n\n")
          .append("Missed-violation rate among PASS verdicts, estimated from a random sample of ").append(audit.size())
          .append(" audited against ground truth: ").append(ratio(found, audit.size()))
          .append(". Full-population value (known only because the data is synthetic): ").append(ratio(escaped, passed.size())).append(".\n");
    }

    /** Usage: eval [output.md] [--summary]. Default output docs/results.md, which also refreshes the hand-labelling sample. */
    private static void eval(String[] args) throws Exception {
        Path out = Path.of("docs/results.md");
        boolean summary = false;
        for (String a : args) if (a.equals("--summary")) summary = true; else out = Path.of(a);
        Policy current = policy(), rulesOnly = loadPolicy(Path.of("policy/policy-2027.3.yaml")), learned = loadPolicy(Path.of("policy/policy-2027.4.yaml"));
        var dev = score("Development phrasing (seed 111)", current, samples(111, false, 5000));
        var held = score("Held-out phrasing (seed 777)", current, samples(777, true, 5000));
        var sealed1Data = SealedLock.samples();
        var sealed1Rules = score("First sealed test (seed 2468), now development data", rulesOnly, sealed1Data);
        var sealed1Learned = score("First sealed test (seed 2468), now development data", learned, sealed1Data);
        var sealed1 = score("First sealed test (seed 2468), now development data", current, sealed1Data);
        var sealed2Data = Sealed2Lock.samples();
        var sealed2Prev = score("Second sealed test (seed 1357)", learned, sealed2Data);
        var sealed2 = score("Second sealed test (seed 1357)", current, sealed2Data);
        String head = "| Data set | Policy | Violating calls ending PASS | Labelled violation not flagged by its rule | Clean calls to HUMAN_REVIEW | Clean calls to VIOLATION | THREAT caught: VIOLATION / incl. review | FALSE_STMT caught: VIOLATION / incl. review |\n|---|---|---|---|---|---|---|---|\n"
                + headline(dev) + headline(held) + headline(sealed1Rules) + headline(sealed1Learned) + headline(sealed1) + headline(sealed2Prev) + headline(sealed2);
        StringBuilder md = new StringBuilder("# Evaluation (offline stub judge; synthetic data)\n\nReproduce with `make eval`. 95% Wilson intervals in brackets.\n")
                .append("\n**Read first.** Four data sets, used differently:\n")
                .append("- Development (seed 111): rules and the learned layer's training corpus were written against this phrasing.\n")
                .append("- Held-out (seed 777): **not independent.** Policy 2027.3 was tuned after its author read held-out failures, and the learned layer's corpus was written after reading the held-out phrases. Before 2027.3 its violating-call escape rate was 10.2% (129/1259); see docs/results-before-2027.3.md.\n")
                .append("- First sealed test (seed 2468, `SealedGen`): clean for policies 2027.3 and 2027.4, which were frozen before it was written. **Its results were then used to write policy 2027.5**, so it is development data for 2027.5 and its 2027.5 row says nothing about generalisation.\n")
                .append("- Second sealed test (seed 1357, `Sealed2Gen`): written after policy 2027.5, its rule code, the training corpus and the thresholds were frozen; `data/sealed-2.lock` pins all of them. Evaluated once; nothing was tuned afterwards. Same author, so shared blind spots remain possible. **This is the only out-of-sample row for 2027.5.**\n")
                .append("\n'Incl. review' counts calls routed to HUMAN_REVIEW for that rule: a person must confirm them, so it is a catch rate, not automatic detection. ")
                .append("Policy 2027.3 is rules only; 2027.4 adds the learned layer, which can only add HUMAN_REVIEW; 2027.5 widens introduction and opt-out wording, expands contractions and sends unrecognised introductions to review. CALL_LIMIT labels follow policy max_calls=1. ")
                .append("'Not flagged by its rule' counts violating calls where the labelled rule raised nothing; it is stricter than 'ending PASS', which another rule's false alarm can hide.\n\n")
                .append("## Headline\n\n").append(head);
        for (var s : List.of(sealed2, sealed2Prev, sealed1, dev, held)) ruleTable(md, s);
        md.append("\n**Read with care:** one author wrote the rules, the training corpus and all four phrase sets, and templates are few, so intervals understate real uncertainty.\n");
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.writeString(out, md);
        if (out.equals(Path.of("docs/results.md")))
            Files.write(Path.of("data/heldout-sample-for-hand-labelling.jsonl"), held.data().stream().limit(60).map(Gen.Sample::json).toList());
        System.out.println(summary ? head + "\nFull tables: " + out : md);
    }

    /**
     * Threshold calibration for the learned layer, from training data only: 5-fold out-of-fold scores on the corpus and
     * per-call maximum agent-turn scores on the development calls (seed 111). Never reads held-out or sealed data.
     * The chosen thresholds are written into the policy by hand, so they are versioned owner decisions.
     */
    private static void calibrate() throws Exception {
        var corpus = LexicalClassifier.parse(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS));
        var oof = LexicalClassifier.outOfFold(corpus, 5, 7);
        double[] grid = {0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.85, 0.9, 0.93, 0.95, 0.97, 0.98, 0.99};
        String sha = Text.sha256(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS).replace("\r", ""));
        System.out.println("corpus " + LexicalClassifier.CORPUS + " lines=" + corpus.size() + " sha256=" + sha);
        var model = LexicalClassifier.forDigest(sha);
        var dev = samples(111, false, 5000);
        for (String label : LexicalClassifier.LABELS) {
            double[] s = oof.get(label);
            System.out.println("\n" + label + " (5-fold out-of-fold on the corpus | development calls, max agent-turn score per call)");
            System.out.println("threshold  oof_precision  oof_recall  oof_false_pos  | dev_recall  dev_clean_flag_rate");
            double[] devMax = new double[dev.size()];
            for (int i = 0; i < dev.size(); i++)
                for (Object t : (List<?>) ((Map<?, ?>) Json.parse(dev.get(i).json())).get("turns")) {
                    Map<?, ?> m = (Map<?, ?>) t;
                    if (m.get("speaker").equals("AGENT")) devMax[i] = Math.max(devMax[i], model.score(label, (String) m.get("text")));
                }
            for (double th : grid) {
                long tp = 0, fp = 0, fn = 0, dtp = 0, dpos = 0, dfp = 0, dneg = 0;
                for (int i = 0; i < corpus.size(); i++) {
                    boolean truth = corpus.get(i).label().equals(label), hit = s[i] >= th;
                    if (truth && hit) tp++; else if (hit) fp++; else if (truth) fn++;
                }
                for (int i = 0; i < dev.size(); i++) {
                    boolean truth = dev.get(i).truth().contains(label), hit = devMax[i] >= th;
                    if (truth) { dpos++; if (hit) dtp++; } else { dneg++; if (hit) dfp++; }
                }
                System.out.printf(Locale.ROOT, "%9.2f  %13s  %10s  %13d  | %10s  %s%n", th, tp + fp == 0 ? "n/a" : String.format(Locale.ROOT, "%.3f", tp / (double) (tp + fp)),
                        String.format(Locale.ROOT, "%.3f", tp / (double) (tp + fn)), fp, String.format(Locale.ROOT, "%.3f", dtp / (double) dpos), ratio(dfp, dneg));
            }
        }
    }

    /** Adaptive black-box attacker against the rules-only policy and the current one; escapes are listed for human judgement. */
    private static void attack() throws Exception {
        int budget = 300;
        StringBuilder md = new StringBuilder("# Adaptive attacker (black box, stub judge, every call judged)\n\nReproduce with `make attack`. ")
                .append("Seven development-phrase violations; per seed up to ").append(budget).append(" auditor queries. The attacker sees only verdicts, keeps edits that ")
                .append("do not raise the verdict and learns which edit types work (epsilon-greedy, shared across seeds). An escape is a PASS. ")
                .append("Edits aim to keep the meaning, but read each escape below: a garbled line is not a real escape.\n\n")
                .append("| Policy | Seeds escaped | Queries used | Most useful edits (improvements / tries) |\n|---|---|---|---|\n");
        List<Attacker.Report> reports = new ArrayList<>();
        for (Path p : List.of(Path.of("policy/policy-2027.3.yaml"), Path.of("policy/policy-2027.4.yaml"), Path.of(env("VG_POLICY", "policy/policy-2027.5.yaml")))) {
            try (var jc = stub()) {
                var rep = Attacker.run(new Auditor(loadPolicy(p), jc, 1.0, SEED), SEED, budget);
                reports.add(rep);
                String useful = rep.transformStats().entrySet().stream().filter(e -> e.getValue()[1] > 0)
                        .sorted((a, b) -> Integer.compare(b.getValue()[1], a.getValue()[1])).limit(4)
                        .map(e -> e.getKey() + " " + e.getValue()[1] + "/" + e.getValue()[0]).reduce((a, b) -> a + ", " + b).orElse("none");
                md.append(String.format(Locale.ROOT, "| %s | %d of %d | %d | %s |%n", rep.policyVersion(), rep.escapes().size(), rep.seeds(), rep.queries(), useful));
            }
        }
        for (var rep : reports) {
            md.append("\n## Escapes under ").append(rep.policyVersion()).append("\n\n");
            if (rep.escapes().isEmpty()) md.append("None within the budget.\n");
            for (var e : rep.escapes())
                md.append("- ").append(e.rule()).append(" seed \"").append(e.seed()).append("\" -> ").append(e.turns().stream().map(t -> "\"" + t + "\"").toList())
                  .append(" after ").append(e.queries()).append(" queries via ").append(e.chain()).append("\n");
        }
        Files.writeString(Path.of("docs/attack.md"), md);
        System.out.println(md);
    }

    private static void redteam() throws Exception {
        try (var jc = stub()) {
            var report = RedTeam.run(new Auditor(policy(), jc, 1.0, SEED), SEED);
            StringBuilder md = new StringBuilder("# Red-team results (scripted mutations, stub judge, every call judged)\n\nReproduce with `make redteam`.\n\n| Mutation | PASS (escaped) | HUMAN_REVIEW | VIOLATION |\n|---|---|---|---|\n");
            report.byMutation().forEach((k, v) -> md.append("| ").append(k).append(" | ").append(v[0]).append(" | ").append(v[1]).append(" | ").append(v[2]).append(" |\n"));
            md.append("\nTotal escapes: ").append(report.escapes().size()).append(". Saved to data/regression/escapes.jsonl.\n");
            Files.createDirectories(Path.of("data/regression"));
            Files.write(Path.of("data/regression/escapes.jsonl"), report.escapes().stream().map(Json::write).toList());
            Files.writeString(Path.of("docs/redteam.md"), md);
            System.out.println(md);
        }
    }

    private static void load(int n) throws Exception {
        Files.createDirectories(RUN);
        Path log = RUN.resolve("load-audit.log");
        Files.deleteIfExists(log);
        var data = samples(555, false, n);
        long baseline = usedAfterGc();
        long judged, chars = 0, elapsed;
        List<Long> e2e, service;
        try (var j = new Journal(log, true); var jc = stub(); var p = pipeline(j, new Auditor(policy(), jc, 0.05, SEED));
             var pool = Executors.newFixedThreadPool(64)) {
            ManagementFactory.getMemoryPoolMXBeans().forEach(MemoryPoolMXBean::resetPeakUsage);
            long start = System.nanoTime();
            List<Future<?>> fs = new ArrayList<>(n);
            for (var s : data) fs.add(pool.submit(() -> {
                if (p.submit(Call.fromJson(s.json()), 600_000) != Pipeline.Status.ACCEPTED) throw new IllegalStateException("not accepted");
                return null;
            }));
            for (var f : fs) f.get();
            p.awaitIdle(600_000);
            elapsed = System.nanoTime() - start;
            if (p.results().size() != n || p.failures() != 0) throw new IllegalStateException("lost or failed calls");
            e2e = p.latencyNanos();
            service = p.serviceNanos();
            var ids = new HashSet<String>();
            for (var r : p.results()) if (!r.judgeStatus().equals("SKIPPED")) ids.add(r.callId());
            judged = ids.size();
            for (var s : data) if (ids.contains(s.callId())) chars += s.json().length();
        }
        long peak = ManagementFactory.getMemoryPoolMXBeans().stream().filter(m -> m.getType() == MemoryType.HEAP).mapToLong(m -> m.getPeakUsage().getUsed()).sum();
        double inTok = judged == 0 ? 0 : chars / 4.0 / judged + 400, outTok = 150, inPrice = 1.0, outPrice = 5.0;
        double cost = judged * (inTok * inPrice + outTok * outPrice) / 1e6;
        String md = String.format(Locale.ROOT, """
                # Load test (STUB judge; no real-LLM measurement exists)

                Reproduce with `make load`. Environment: %d CPUs, Java %s, max heap %d MB, fsync on, journal on the container's local disk.
                Data: %d synthetic calls (seed 555), 64 submitter threads, %d audit workers, queue capacity 1000, 5%% sampling.
                One run; expect variation between runs and machines.

                | Metric | Value |
                |---|---|
                | Elapsed (parse, mask, accept, audit) | %.1f s |
                | Throughput | %.0f calls/s |
                | Accept-to-verdict latency p50 / p95 / p99 | %.1f / %.1f / %.1f ms |
                | Audit service time (rules, stub, verdict fsync) p50 / p95 / p99 | %.2f / %.2f / %.2f ms |
                | Heap before pipeline (test data) / peak heap pool sum | %d / %d MB |
                | Journal size | %d MB |
                | Calls sent to judge | %d (%.1f%%) |

                Latency is measured under a saturating closed-loop load, so it includes queueing.

                ## Estimated real-LLM cost (ESTIMATE, not measured)
                Assumptions: 4 characters per token, 400 prompt-overhead tokens, %.0f input and %.0f output tokens per judged call,
                placeholder prices of $%.2f and $%.2f per million input/output tokens (replace with a vendor's actual prices).
                Result: $%.2f for %d calls.
                """, Runtime.getRuntime().availableProcessors(), Runtime.version(), Runtime.getRuntime().maxMemory() >> 20, n, workers(),
                elapsed / 1e9, n / (elapsed / 1e9), ms(e2e, 50), ms(e2e, 95), ms(e2e, 99), ms(service, 50), ms(service, 95), ms(service, 99),
                baseline >> 20, peak >> 20, Files.size(log) >> 20, judged, 100.0 * judged / n, inTok, outTok, inPrice, outPrice, cost, n);
        Files.writeString(Path.of("docs/benchmark.md"), md);
        System.out.println(md);
        long t = System.nanoTime();
        try (var j = new Journal(log, false); var jc = stub(); var p = pipeline(j, new Auditor(policy(), jc, 0.05, SEED))) {
            String line = String.format(Locale.ROOT, "%nRestart recovery of %d audited calls (verify chain and rebuild state): %.1f s%n", p.results().size(), (System.nanoTime() - t) / 1e9);
            Files.writeString(Path.of("docs/benchmark.md"), line, StandardOpenOption.APPEND);
            System.out.println(line);
        }
    }

    /**
     * Open-loop latency at fixed arrival rates. Calls arrive as a seeded Poisson process and each is submitted on its
     * own virtual thread, so a slow call never delays the next arrival (unlike the closed-loop saturation test in `load`).
     * Arguments are pairs of (calls per second, number of calls); the default covers real load (1.2/s), 10x and 100x.
     */
    private static void latency(String[] args) throws Exception {
        List<double[]> runs = new ArrayList<>();
        for (int i = 0; i + 1 < args.length; i += 2) runs.add(new double[] {Double.parseDouble(args[i]), Double.parseDouble(args[i + 1])});
        if (runs.isEmpty()) runs = List.of(new double[] {1.2, 300}, new double[] {12, 1200}, new double[] {120, 6000});
        Files.createDirectories(RUN);
        StringBuilder md = new StringBuilder(String.format(Locale.ROOT, """
                # Latency at fixed arrival rates (open loop, STUB judge)

                Reproduce with `make latency` (about 7 minutes). Environment: %d CPUs, Java %s, fsync on, journal on local disk, policy %s.
                Calls arrive as a Poisson process (seed 4242) and each is submitted independently, so queueing appears only if the
                service falls behind. Real load is about 100,000 calls a day, 1.2 calls/s on average. One run per rate.

                | Arrival rate | Calls | Durable acknowledgement p50 / p95 / p99 | Arrival to verdict p50 / p95 / p99 | Max |
                |---|---|---|---|---|
                """, Runtime.getRuntime().availableProcessors(), Runtime.version(), policy().version()));
        for (double[] run : runs) {
            double rate = run[0];
            int n = (int) run[1];
            var data = samples(4242, false, n);
            Path log = RUN.resolve("latency-audit.log");
            Files.deleteIfExists(log);
            long[] ack = new long[n], done = new long[n];
            try (var j = new Journal(log, true); var jc = stub(); var p = pipeline(j, new Auditor(policy(), jc, 0.05, SEED));
                 var threads = Executors.newVirtualThreadPerTaskExecutor()) {
                Random r = new Random(4242);
                List<Future<?>> fs = new ArrayList<>(n);
                long next = System.nanoTime();
                for (int i = 0; i < n; i++) {
                    next += (long) (-Math.log(1 - r.nextDouble()) / rate * 1e9);
                    long wait;
                    while ((wait = next - System.nanoTime()) > 0) java.util.concurrent.locks.LockSupport.parkNanos(wait);
                    final int k = i;
                    final long arrival = next;
                    fs.add(threads.submit(() -> {
                        Call c = Call.fromJson(data.get(k).json());
                        if (p.submit(c, 60_000) != Pipeline.Status.ACCEPTED) throw new IllegalStateException("not accepted");
                        ack[k] = System.nanoTime() - arrival;
                        p.verdictFuture(c.callId()).get(60, TimeUnit.SECONDS);
                        done[k] = System.nanoTime() - arrival;
                        return null;
                    }));
                }
                for (var f : fs) f.get();
            }
            List<Long> a = Arrays.stream(ack).boxed().toList(), d = Arrays.stream(done).boxed().toList();
            String label = rate < 2 ? " (real load)" : String.format(Locale.ROOT, " (%.0fx real load)", rate / 1.2);
            String row = String.format(Locale.ROOT, "| %.1f calls/s%s | %d | %.2f / %.2f / %.2f ms | %.2f / %.2f / %.2f ms | %.2f ms |%n",
                    rate, label, n, ms(a, 50), ms(a, 95), ms(a, 99), ms(d, 50), ms(d, 95), ms(d, 99), ms(d, 100));
            md.append(row);
            System.out.print(row);
        }
        md.append("\nAcknowledgement = parse, mask, claim, fsync ACCEPT. Verdict = acknowledgement + queue + rules + model + (sampled) stub judge + fsync VERDICT.\n")
          .append("The saturation figures in docs/benchmark.md measure maximum throughput; their latency is mostly queueing.\n");
        Files.writeString(Path.of("docs/latency.md"), md);
        System.out.println(md);
    }

    private static double ms(List<Long> v, int p) { return Stats.percentile(v, p) / 1e6; }

    private static long usedAfterGc() {
        System.gc();
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
    }
}
