package voiceguard;

import java.nio.file.*;
import java.util.*;
import static voiceguard.Fixtures.*;
import static voiceguard.TestRunner.*;

class PrivacyTest {
    private static String digits(Random r, int n, String sep) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) { if (i > 0 && i % 4 == 0) b.append(sep); b.append(r.nextInt(10)); }
        return b.toString();
    }

    static String secret(Random r) {
        String sep = List.of("", " ", "-", ".", " - ").get(r.nextInt(5));
        return switch (r.nextInt(4)) {
            case 0 -> "+91 " + digits(r, 10, sep);
            case 1 -> digits(r, 12, sep);
            case 2 -> digits(r, 9 + r.nextInt(10), sep);
            default -> "ABCPE" + sep + digits(r, 4, "") + sep + "F";
        };
    }

    @Test void randomIdentifiersAreAlwaysMasked() {
        Random r = new Random(1);
        for (int i = 0; i < 5000; i++) {
            String s = secret(r), masked = Masker.mask("my number is " + s + " okay");
            check(!masked.contains(s), "leaked: " + masked);
            check(!masked.matches(".*\\d{4}.*"), "digits left: " + masked);
            eq(masked, Masker.mask(masked));
        }
    }

    @Test void unicodeAndSpokenDigitsAreMasked() {
        for (String s : List.of("९८७६५४३२१०", "９８７６５４３２１０", "98765​43210", "nine eight seven six five four three two one zero"))
            check(Masker.mask("call " + s).contains("[NUMBER]"), "leaked " + s);
    }

    @Test void judgeAndJournalNeverSeeIdentifiers() throws Exception {
        Random r = new Random(2);
        List<String> secrets = new ArrayList<>(), seen = Collections.synchronizedList(new ArrayList<>());
        Path file = tempJournal();
        Judge spy = c -> { seen.add(Json.write(c.toJson())); return "{\"verdict\":\"PASS\",\"findings\":[]}"; };
        try (var j = new Journal(file, false); var jc = new JudgeClient(spy, 1000, 4);
             var p = new Pipeline(j, new Auditor(policy(), jc, 1.0, 1), new Breaker(100, 100, 1), 2, 16)) {
            for (int i = 0; i < 50; i++) {
                String s = secret(r);
                secrets.add(s);
                var m = withTurns("c" + i, "A:Hello, my name is Asha from Acme Finance.", "C:Reach me at " + s);
                p.submit(call(m), 1000);
            }
            p.awaitIdle(5000);
        }
        eq(50, seen.size());
        String all = String.join("", seen) + Files.readString(file);
        for (String s : secrets) check(!all.contains(s), "leaked " + s);
    }

    @Test void maskingDoesNotSwallowOrdinarySentences() {
        String s = "Pay today 5000 I will hurt you";
        eq(s, Masker.mask(s));
        for (String pan : List.of("ABCPE1234F", "abcpe1234f", "ABCPE 1234 F", "a b c p e 1 2 3 4 f"))
            eq("pan [PAN]", Masker.mask("pan " + pan));
    }

    @Test void identifierLikeCallIdIsRejected() {
        try { call(base("c-9876543210")); throw new AssertionError("accepted"); } catch (Call.InvalidCall expected) {}
    }

    /** Anything accepted must be restorable from its persisted form, or restart would fail. */
    @Test void everyAcceptedCallSurvivesRestart() throws Exception {
        List<String> odd = List.of("x".repeat(1993) + "1234567", "a@b.cd ".repeat(285), "​", "bad \uD800 surrogate", "line sep \u0000");
        int n = 0, accepted = 0;
        for (String text : odd) {
            Path file = tempJournal();
            Call c;
            try { c = call(withTurns("c" + n++, "A:" + text)); } catch (Call.InvalidCall rejected) { continue; }
            accepted++;
            try (var j = new Journal(file, false); var jc = new JudgeClient(new Judge.Stub(), 1000, 1);
                 var p = new Pipeline(j, new Auditor(policy(), jc, 0, 1), new Breaker(10, 10, 1), 1, 4)) {
                p.submit(c, 1000);
                p.awaitIdle(5000);
            }
            try (var j = new Journal(file, false)) { eq(2, j.recovered().size()); Call.restore((Map<?, ?>) j.recovered().get(0).data().get("call"), c.contentHash()); }
            catch (RuntimeException e) { throw new AssertionError("input #" + (n - 1) + " cannot be recovered: " + e.getMessage()); }
        }
        check(accepted > 0, "no input was accepted, so nothing was tested");
    }
}
