package voiceguard;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static voiceguard.TestRunner.*;

/**
 * Guards the second sealed test set: its output and the frozen 2027.5 detector must match data/sealed-2.lock; its
 * phrasing must not appear in training, development, held-out or the first sealed set; and rule code must not know it exists.
 */
class Sealed2Test {
    @Test void sealed2DataMatchesLock() throws Exception {
        check(Files.exists(Sealed2Lock.FILE), "data/sealed-2.lock missing");
        eq(Sealed2Lock.stored().get("sealed-2"), Sealed2Lock.current().get("sealed-2"));
    }

    /** Changing policy 2027.5, the corpus or a rule-deciding source file after seeing sealed-2 results fails here. */
    @Test void frozenDetectorMatchesLock() throws Exception {
        var stored = Sealed2Lock.stored();
        var now = Sealed2Lock.current();
        for (String key : now.keySet()) if (!key.equals("sealed-2")) eq(stored.get(key), now.get(key));
        eq(now.size(), stored.size());
    }

    private static Set<String> generatedTurns(Gen g) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < 2000; i++)
            for (Object t : (List<?>) ((Map<?, ?>) Json.parse(g.next(i).json())).get("turns")) out.add(Text.normalise((String) ((Map<?, ?>) t).get("text")));
        return out;
    }

    @Test void sealed2PhrasingSharesNothingWithAnyOtherData() {
        Set<String> other = new HashSet<>(generatedTurns(new Gen(111, false)));
        other.addAll(generatedTurns(new Gen(777, true)));
        for (var e : LexicalClassifier.parse(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS))) other.add(Text.normalise(e.text()));
        for (String p : SealedGen.allPhrases()) other.add(Text.normalise(p));
        List<String> shared = Sealed2Gen.allPhrases().stream().filter(p -> other.contains(Text.normalise(p))).toList();
        check(shared.isEmpty(), "second sealed phrasing appears elsewhere: " + shared);
    }

    /** Hygiene only: a malformed generated call would be rejected at the door and silently drop out of the evaluation. */
    @Test void everyGeneratedCallIsValid() {
        for (var s : Sealed2Lock.samples()) Call.fromJson(s.json());
        long bad = Sealed2Lock.samples().stream().filter(s -> !s.truth().isEmpty()).count();
        check(bad > 1000 && bad < 1500, "unexpected share of violating calls: " + bad);
    }

    @Test void ruleCodeAndPoliciesNeverReferenceSealed2Data() throws Exception {
        for (String f : List.of("RuleEngine", "Policy", "Auditor", "Judge", "JudgeClient", "Text", "Masker", "Call", "LexicalClassifier")) {
            String src = Files.readString(Path.of("src/voiceguard/" + f + ".java")).toLowerCase(Locale.ROOT);
            check(!src.contains("sealed2") && !src.contains("sealed-2"), f + ".java references the second sealed set");
        }
        try (Stream<Path> files = Files.list(Path.of("src/voiceguard"))) {
            List<String> users = files.filter(p -> { try { return Files.readString(p).contains("new Sealed2Gen("); } catch (Exception e) { return false; } })
                    .map(p -> p.getFileName().toString()).sorted().toList();
            eq(List.of("Sealed2Lock.java"), users);
        }
        try (Stream<Path> yamls = Files.list(Path.of("policy"))) {
            for (Path yaml : yamls.toList()) {
                String text = Text.normalise(Files.readString(yaml));
                for (String phrase : Sealed2Gen.violationPhrases())
                    check(!text.contains(Text.normalise(phrase)), yaml + " contains a second-sealed phrase: " + phrase);
            }
        }
    }
}
