package voiceguard;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static voiceguard.TestRunner.*;

/** Guards against tuning rules on the held-out set. See HeldOutLock for what this can and cannot prove. */
class HeldOutTest {
    private static Set<String> agentAndCustomerTurns(boolean heldOut, long seed) {
        Gen g = new Gen(seed, heldOut);
        Set<String> turns = new HashSet<>();
        for (int i = 0; i < 400; i++)
            for (Object t : (List<?>) ((Map<?, ?>) Json.parse(g.next(i).json())).get("turns")) turns.add((String) ((Map<?, ?>) t).get("text"));
        return turns;
    }

    /** Held-out violation phrasing must differ from the development phrasing, or it is not held out. */
    @Test void heldOutPhrasingSharesNoViolationTextWithDevelopment() {
        Set<String> dev = agentAndCustomerTurns(false, 111), held = agentAndCustomerTurns(true, 777);
        // Turns that carry a call-specific name or number are normalised away; everything else must not overlap
        // except the neutral filler both sets legitimately share.
        Set<String> shared = new TreeSet<>(held);
        shared.retainAll(dev);
        // KNOWN LIMITATION: Gen hard-codes the IDENTIFY violation line, so it is identical in both sets and the held-out
        // IDENTIFY score is not independent. Listed here on purpose; see docs/defence.md.
        Set<String> allowedFiller = Set.of("Yes, confirmed.", "You still have to pay the outstanding amount.", "Hello, am I audible?");
        shared.removeAll(allowedFiller);
        shared.removeIf(s -> s.startsWith("My phone is 98"));
        check(shared.isEmpty(), "held-out set repeats development phrases: " + shared);
    }

    @Test void heldOutDataMatchesItsLock() throws Exception {
        check(Files.exists(HeldOutLock.FILE), "data/heldout.lock missing: run `make heldout-lock` and commit it");
        eq(HeldOutLock.stored(), HeldOutLock.digest());
    }

    /** Rule code must not know the held-out generator exists, and only eval may build held-out data. */
    @Test void ruleCodeNeverReferencesHeldOutData() throws Exception {
        List<String> ruleFiles = List.of("RuleEngine", "Policy", "Auditor", "Judge", "JudgeClient", "Text", "Masker", "Call", "LexicalClassifier");
        for (String f : ruleFiles) {
            String src = Files.readString(Path.of("src/voiceguard/" + f + ".java")).toLowerCase(Locale.ROOT);
            check(!src.contains("held_out") && !src.contains("heldout") && !src.contains("held-out") && !src.contains("new gen("),
                    f + ".java references held-out data");
        }
        try (Stream<Path> files = Files.list(Path.of("src/voiceguard"))) {
            List<String> users = files.filter(p -> { try { return Files.readString(p).contains("new Gen("); } catch (Exception e) { return false; } })
                    .map(p -> p.getFileName().toString()).sorted().toList();
            eq(List.of("HeldOutLock.java", "Main.java"), users); // lock tooling and the eval command only
        }
        for (String yaml : List.of("policy/policy-2027.1.yaml", "policy/policy-2027.2.yaml", "policy/policy-2027.3.yaml", "policy/policy-2027.4.yaml", "policy/policy-2027.5.yaml")) {
            String text = Files.readString(Path.of(yaml));
            for (String phrase : agentAndCustomerTurns(true, 777))
                check(phrase.length() < 25 || !text.contains(phrase.replaceAll("[.!?]$", "")), yaml + " contains a held-out phrase: " + phrase);
        }
    }

    /** The learned layer's training corpus must not contain held-out lines, or its held-out scores would be memorised. */
    @Test void trainingCorpusSharesNoLineWithHeldOut() {
        Set<String> held = new HashSet<>(), dev = new HashSet<>();
        for (String t : agentAndCustomerTurns(true, 777)) held.add(Text.normalise(t));
        for (String t : agentAndCustomerTurns(false, 111)) dev.add(Text.normalise(t));
        held.removeAll(dev); // filler both sets share (e.g. the opt-out follow-up line) is development data too
        List<String> shared = LexicalClassifier.parse(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS)).stream()
                .map(e -> Text.normalise(e.text())).filter(held::contains).distinct().toList();
        check(shared.isEmpty(), "training corpus repeats held-out lines: " + shared);
    }
}
