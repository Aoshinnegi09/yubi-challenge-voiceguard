package voiceguard;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static voiceguard.Fixtures.*;
import static voiceguard.TestRunner.*;

class InvariantTest {
    private static final String PASS_JSON = "{\"verdict\":\"PASS\",\"findings\":[]}";

    private static long verdictEntries(Path file) throws IOException {
        return Journal.scan(file).entries().stream().filter(e -> e.type().equals("VERDICT")).count();
    }

    @Test void concurrentDuplicatesGiveExactlyOneVerdictEach() throws Exception {
        Path file = tempJournal();
        try (var j = new Journal(file, true); var jc = new JudgeClient(new Judge.Stub(), 1000, 8);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0.5, 1), new Breaker(50, 50, 1), 4, 32);
             var pool = Executors.newFixedThreadPool(16)) {
            List<Call> calls = new ArrayList<>();
            for (int i = 0; i < 100; i++) calls.add(call(base("c" + i)));
            List<Future<?>> fs = new ArrayList<>();
            for (int rep = 0; rep < 10; rep++) for (Call c : calls) fs.add(pool.submit(() -> p.submit(c, 5000)));
            for (var f : fs) f.get();
            p.awaitIdle(10000);
        }
        eq(100L, verdictEntries(file));
    }

    @Test void sameIdWithDifferentContentIsAConflict() throws Exception {
        try (var j = new Journal(tempJournal(), false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(10, 10, 1), 1, 4)) {
            eq(Pipeline.Status.ACCEPTED, p.submit(call(base("c1")), 100));
            var m = base("c1");
            m.put("duration_seconds", 5L);
            eq(Pipeline.Status.CONFLICT, p.submit(call(m), 100));
        }
    }

    @Test void redeliveryWithReorderedKeysIsStillADuplicate() {
        var m = base("c1");
        var reversed = new LinkedHashMap<String, Object>();
        var keys = new ArrayList<>(m.keySet());
        Collections.reverse(keys);
        keys.forEach(k -> reversed.put(k, m.get(k)));
        eq(call(m).contentHash(), call(reversed).contentHash());
    }

    @Test void fullQueueAppliesBackpressure() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Judge slow = c -> { release.await(); return PASS_JSON; };
        try (var j = new Journal(tempJournal(), false); var jc = new JudgeClient(slow, 20000, 4);
             var p = new Pipeline(j, new Auditor(policy(), jc, 1.0, 1), new Breaker(10, 10, 1), 1, 2)) {
            eq(Pipeline.Status.ACCEPTED, p.submit(call(base("a")), 50));
            eq(Pipeline.Status.ACCEPTED, p.submit(call(base("b")), 50));
            eq(Pipeline.Status.BUSY, p.submit(call(base("c")), 50));
            release.countDown();
            p.awaitIdle(5000);
        }
    }

    @Test void judgeFailuresNeverPass() throws Exception {
        Map<String, Judge> bad = new LinkedHashMap<>();
        bad.put("TIMEOUT", c -> { Thread.sleep(5000); return PASS_JSON; });
        bad.put("ERROR", c -> { throw new IOException("down"); });
        for (String out : List.of("", "PASS", "{}", "{\"verdict\":\"OK\",\"findings\":[]}", "{\"verdict\":\"VIOLATION\",\"findings\":[]}",
                "{\"verdict\":\"PASS\",\"findings\":[],\"x\":1}",
                "{\"verdict\":\"VIOLATION\",\"findings\":[{\"rule_id\":\"THREAT\",\"turn\":0,\"quote\":\"never said this line\",\"reason\":\"r\"}]}"))
            bad.put("BAD_OUTPUT " + out, c -> out);
        bad.put("BAD_OUTPUT null", c -> null);
        for (var e : bad.entrySet()) {
            try (var jc = new JudgeClient(e.getValue(), 100, 2)) {
                var r = new Auditor(policy(), jc, 1.0, 1).audit(call(base("c1")));
                eq(Verdict.HUMAN_REVIEW, r.verdict());
                eq(e.getKey().split(" ")[0], r.judgeStatus());
            }
        }
    }

    @Test void judgeCannotOverrideDeterministicViolation() {
        try (var jc = new JudgeClient(c -> PASS_JSON, 1000, 1)) {
            var m = base("c1");
            m.put("party", "THIRD_PARTY");
            eq(Verdict.VIOLATION, new Auditor(policy(), jc, 1.0, 1).audit(call(m)).verdict());
        }
        for (Verdict a : Verdict.values()) for (Verdict b : Verdict.values()) check(a.stricter(b).compareTo(a) >= 0, "weakened");
    }

    @Test void judgePassCannotClearAReviewFlag() {
        try (var jc = new JudgeClient(c -> PASS_JSON, 1000, 1)) {
            var m = withTurns("c1", "A:Hello, my name is Asha from Acme Finance.", "A:Please be careful with your answers.");
            eq(Verdict.HUMAN_REVIEW, new Auditor(policy(), jc, 0, 1).audit(call(m)).verdict());
        }
    }

    @Test void failedJournalWriteLeavesNoAcceptance() throws Exception {
        var j = new Journal(tempJournal(), true);
        try (var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(10, 10, 1), 1, 4)) {
            j.close();
            try { p.submit(call(base("c1")), 100); throw new AssertionError("accepted without durability"); } catch (RuntimeException expected) {}
            eq(Optional.empty(), p.verdict("c1"));
            eq(false, p.healthy());
        }
    }

    /** Kills a real JVM mid-flight, then checks every acknowledged call gets exactly one verdict after restart. */
    @Test void crashAndRestartLosesNoAcceptedCall() throws Exception {
        Path file = tempJournal();
        Process child = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp", System.getProperty("java.class.path"),
                CrashChild.class.getName(), file.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        List<String> acked = new ArrayList<>();
        try (var r = child.inputReader()) {
            for (String l; (l = r.readLine()) != null;) {
                if (l.startsWith("ACK ")) acked.add(l.substring(4));
                if (acked.size() == 60) { child.destroyForcibly(); break; }
            }
        }
        child.waitFor();
        eq(60, acked.size());
        Files.writeString(file, "torn partial line", StandardOpenOption.APPEND);
        try (var j = new Journal(file, true); var jc = new JudgeClient(new Judge.Stub(), 1000, 4);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(1000, 1000, 1), 4, 8)) {
            p.awaitIdle(20000);
            for (String id : acked) check(p.verdict(id).isPresent(), "lost " + id);
        }
        var entries = Journal.scan(file).entries();
        long accepts = entries.stream().filter(e -> e.type().equals("ACCEPT")).count();
        eq(accepts, verdictEntries(file));
        eq(accepts, entries.stream().filter(e -> e.type().equals("VERDICT")).map(e -> e.data().get("call_id")).distinct().count());
    }

    @Test void changedPolicyWithoutVersionBumpIsRefused() throws Exception {
        Path file = tempJournal();
        try (var j = new Journal(file, false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
             var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(10, 10, 1), 1, 4)) {
            p.submit(call(base("c1")), 100);
            p.awaitIdle(5000);
        }
        Policy edited = Policy.parse(Files.readString(Path.of("policy/policy-2027.3.yaml")) + "# edit\n");
        try (var j = new Journal(file, false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1)) {
            try { new Pipeline(j, new Auditor(edited, jc, 0, 1), new Breaker(10, 10, 1), 1, 4); throw new AssertionError("started"); }
            catch (IllegalStateException expected) {}
        }
    }
}
