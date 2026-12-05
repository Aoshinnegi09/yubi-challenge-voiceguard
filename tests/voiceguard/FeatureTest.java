package voiceguard;

import java.nio.file.*;
import java.util.*;
import static voiceguard.Fixtures.*;
import static voiceguard.TestRunner.*;

class FeatureTest {
    /** Cases the red team once slipped past the rules; none may ever pass again. */
    @Test void redTeamRegressionCasesNeverPass() throws Exception {
        var lines = Files.readAllLines(Path.of("data/regression/fixed.jsonl"));
        check(!lines.isEmpty(), "no regression cases");
        try (var jc = new JudgeClient(new Judge.Stub(), 1000, 1)) {
            var a = new Auditor(policy(), jc, 1.0, 1);
            for (String l : lines) {
                var call = (Map<?, ?>) ((Map<?, ?>) Json.parse(l)).get("call");
                check(a.audit(Call.fromJson(Json.write(call))).verdict() != Verdict.PASS, "escaped again: " + l);
            }
        }
    }

    @Test void generatedDataIsAlwaysValid() {
        for (long seed : new long[] {1, 555, 20261204, Long.MAX_VALUE}) {
            Gen g = new Gen(seed, seed % 2 == 0);
            for (int i = 0; i < 200; i++) Call.fromJson(g.next(i).json());
        }
    }

    @Test void wilsonKnownValues() {
        double[] a = Stats.wilson(0, 100), b = Stats.wilson(5, 10);
        check(a[0] == 0 && Math.abs(a[1] - 0.036994) < 1e-4, Arrays.toString(a));
        check(Math.abs(b[0] - 0.236593) < 1e-4 && Math.abs(b[1] - 0.763407) < 1e-4, Arrays.toString(b));
        eq(1.0, Stats.wilson(0, 0)[1]);
    }

    @Test void samplingIsReproducibleAndNearRate() {
        try (var jc = new JudgeClient(new Judge.Stub(), 100, 1)) {
            var a = new Auditor(policy(), jc, 0.1, 7);
            int n = 0;
            for (int i = 0; i < 20000; i++) { boolean s = a.sampled("c" + i); eq(s, a.sampled("c" + i)); if (s) n++; }
            check(n > 1800 && n < 2200, "sampled " + n);
        }
    }

    @Test void tamperingIsDetected() throws Exception {
        Path file = tempJournal();
        try (var j = new Journal(file, false)) { for (int i = 0; i < 5; i++) j.append("RELEASE", Json.obj("agent_version", "v" + i)); }
        List<String> lines = Files.readAllLines(file);
        for (List<String> tampered : List.of(
                List.of(lines.get(0), lines.get(1).replace("v1", "v9"), lines.get(2)),
                List.of(lines.get(0), lines.get(2)),
                List.of(lines.get(1), lines.get(0)))) {
            Files.write(file, tampered);
            try { Journal.scan(file); throw new AssertionError("undetected"); } catch (Journal.Corrupt expected) {}
        }
    }

    @Test void replayAddsOneVerdictPerVersionAndReportsChanges() throws Exception {
        Path file = tempJournal();
        var m = base("c1");
        m.put("prior_calls", List.of("2027-02-10T09:00:00+05:30", "2027-02-10T10:00:00+05:30"));
        Policy first = Policy.load(Path.of("policy/policy-2027.1.yaml")); // the audit being replayed was made under 2027.1
        try (var j = new Journal(file, false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
             var p = new Pipeline(j, new Auditor(first, jc, 0, 1), new Breaker(10, 10, 1), 1, 4)) {
            p.submit(call(m), 100);
            p.awaitIdle(5000);
        }
        Policy next = Policy.load(Path.of("policy/policy-2027.2.yaml"));
        for (int round = 0; round < 2; round++) {
            try (var j = new Journal(file, false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1)) {
                var changed = Pipeline.replay(j, new Auditor(next, jc, 0, 1));
                eq(1, changed.size());
                eq("VIOLATION", changed.get(0).get("after"));
            }
        }
        eq(2L, Journal.scan(file).entries().stream().filter(e -> e.type().equals("VERDICT")).count());
    }

    @Test void breakerTripsAtThresholdAndReleases() {
        var b = new Breaker(10, 5, 0.4);
        for (int i = 0; i < 4; i++) b.record("a", true);
        eq(false, b.isQuarantined("a"));
        b.record("a", false);
        eq(true, b.isQuarantined("a"));
        b.release("a");
        eq(false, b.isQuarantined("a"));
    }

    @Test void httpApiRoundTrip() throws Exception {
        try (var j = new Journal(tempJournal(), false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(10, 10, 1), 1, 4); var s = new Server(p, "127.0.0.1", 0)) {
            var http = java.net.http.HttpClient.newHttpClient();
            String url = "http://127.0.0.1:" + s.port();
            java.util.function.BiFunction<String, String, Integer> post = (path, body) -> {
                try {
                    return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + path)).POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode();
                } catch (Exception e) { throw new AssertionError(e); }
            };
            eq(202, post.apply("/calls", Json.write(base("c1"))));
            eq(200, post.apply("/calls", Json.write(base("c1"))));
            eq(400, post.apply("/calls", "nonsense"));
            eq(413, post.apply("/calls", "x".repeat(300_000)));
            p.awaitIdle(5000);
            for (String path : List.of("/verdicts/c1", "/review", "/metrics", "/health", "/"))
                eq(200, http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + path)).build(), java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }
}
