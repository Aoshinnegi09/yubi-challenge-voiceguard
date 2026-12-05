package voiceguard;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static voiceguard.TestRunner.*;

/**
 * Guards the sealed test set: its output, and the frozen 2027.4 system it was written against, must match
 * data/sealed.lock; its phrasing must not appear in training, development or held-out data; and rule code must not
 * know it exists. Re-recording the lock (`make sealed-lock`) is possible but shows in the git diff.
 */
class SealedTest {
    @Test void sealedDataMatchesLock() throws Exception {
        check(Files.exists(SealedLock.FILE), "data/sealed.lock missing");
        eq(SealedLock.stored().get("sealed"), SealedLock.current().get("sealed"));
    }

    /** Changing policy 2027.4 or the training corpus after seeing sealed results fails here. */
    @Test void frozenSystemMatchesLock() throws Exception {
        var stored = SealedLock.stored();
        var now = SealedLock.current();
        eq(stored.get("policy-2027.4"), now.get("policy-2027.4"));
        eq(stored.get("corpus"), now.get("corpus"));
    }

    private static Set<String> generatedTurns(boolean heldOut, long seed) {
        Gen g = new Gen(seed, heldOut);
        Set<String> out = new HashSet<>();
        for (int i = 0; i < 2000; i++)
            for (Object t : (List<?>) ((Map<?, ?>) Json.parse(g.next(i).json())).get("turns")) out.add(Text.normalise((String) ((Map<?, ?>) t).get("text")));
        return out;
    }

    @Test void sealedPhrasingSharesNothingWithTrainingDevelopmentOrHeldOut() {
        Set<String> other = new HashSet<>(generatedTurns(false, 111));
        other.addAll(generatedTurns(true, 777));
        for (var e : LexicalClassifier.parse(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS))) other.add(Text.normalise(e.text()));
        List<String> shared = SealedGen.allPhrases().stream().filter(p -> other.contains(Text.normalise(p))).toList();
        check(shared.isEmpty(), "sealed phrasing appears elsewhere: " + shared);
    }

    @Test void ruleCodeAndPoliciesNeverReferenceSealedData() throws Exception {
        for (String f : List.of("RuleEngine", "Policy", "Auditor", "Judge", "JudgeClient", "Text", "Masker", "Call", "LexicalClassifier")) {
            String src = Files.readString(Path.of("src/voiceguard/" + f + ".java")).toLowerCase(Locale.ROOT);
            check(!src.contains("sealed"), f + ".java references the sealed set");
        }
        try (Stream<Path> files = Files.list(Path.of("src/voiceguard"))) {
            List<String> users = files.filter(p -> { try { return Files.readString(p).contains("new SealedGen("); } catch (Exception e) { return false; } })
                    .map(p -> p.getFileName().toString()).sorted().toList();
            eq(List.of("SealedLock.java"), users);
        }
        try (Stream<Path> yamls = Files.list(Path.of("policy"))) {
            for (Path yaml : yamls.toList()) {
                String text = Text.normalise(Files.readString(yaml));
                for (String phrase : SealedGen.violationPhrases())
                    check(!text.contains(Text.normalise(phrase)), yaml + " contains a sealed phrase: " + phrase);
            }
        }
    }
}
