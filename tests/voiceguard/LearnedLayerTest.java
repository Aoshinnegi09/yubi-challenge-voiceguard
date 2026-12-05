package voiceguard;

import java.nio.file.*;
import java.util.*;
import static voiceguard.TestRunner.*;

/** The learned layer (policy 2027.4): reproducible, pinned to its corpus, and only ever adds HUMAN_REVIEW. */
class LearnedLayerTest {
    private static final Policy RULES_ONLY = Fixtures.policy();
    private static final Policy WITH_MODEL = load("policy/policy-2027.4.yaml");

    private static Policy load(String path) {
        try { return Policy.load(Path.of(path)); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static Verdict.Result audit(Policy p, String... lines) {
        try (var jc = new JudgeClient(new Judge.Stub(), 2000, 4)) {
            return new Auditor(p, jc, 0.0, 1).audit(Fixtures.call(Fixtures.withTurns("learned-" + lines.length, lines)));
        }
    }

    @Test void trainingIsDeterministic() {
        String text = LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS);
        var a = LexicalClassifier.train(LexicalClassifier.parse(text), 99);
        var b = LexicalClassifier.train(LexicalClassifier.parse(text), 99);
        for (String line : List.of("We will make you suffer for every rupee.", "Thank you for your time.", "Officers will reach your address within the hour."))
            for (String label : LexicalClassifier.LABELS) eq(a.score(label, line), b.score(label, line));
    }

    @Test void corpusEditWithoutPolicyBumpIsRefused() {
        boolean refused = false;
        try { LexicalClassifier.forDigest("0".repeat(64)); } catch (IllegalStateException e) { refused = e.getMessage().contains("bump the policy version"); }
        check(refused, "a policy pinning a different corpus digest must be refused");
        String yaml = load2027_4Text().replaceAll("model_corpus_digest: [0-9a-f]{64}", "model_corpus_digest: " + "1".repeat(64));
        refused = false;
        try { RuleEngine.preload(Policy.parse(yaml)); } catch (IllegalStateException e) { refused = true; }
        check(refused, "preload must fail at start-up, not per call");
    }

    private static String load2027_4Text() {
        try { return Files.readString(Path.of("policy/policy-2027.4.yaml")); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    @Test void expansionIsBoundedAndReproducible() {
        var once = LexicalClassifier.expand("{a|b|c} {d|e|f} {g|h|i} {j|k}");
        eq(LexicalClassifier.MAX_EXPANSIONS, once.size());
        eq(once, LexicalClassifier.expand("{a|b|c} {d|e|f} {g|h|i} {j|k}"));
        eq(List.of("x y", "x z"), LexicalClassifier.expand("x {y|z}"));
    }

    /** A threat no listed phrase covers: rules alone pass it; the learned layer routes it to a person, never to VIOLATION. */
    @Test void learnedLayerAddsReviewOnlyWhereNoPhraseMatched() {
        String[] call = {"A:Hello, my name is Asha calling from Acme Finance.", "A:We will make you suffer for every rupee.", "C:Okay."};
        eq(Verdict.PASS, audit(RULES_ONLY, call).verdict());
        var r = audit(WITH_MODEL, call);
        eq(Verdict.HUMAN_REVIEW, r.verdict());
        check(r.findings().stream().anyMatch(f -> f.ruleId().equals("THREAT") && f.reason().startsWith("learned classifier")), "no learned finding: " + r.findings());
        check(r.findings().stream().filter(f -> f.reason().startsWith("learned")).allMatch(f -> f.outcome() == Verdict.HUMAN_REVIEW), "learned finding above review");
    }

    @Test void learnedLayerNeverWeakensARuleViolation() {
        var r = audit(WITH_MODEL, "A:Hello, my name is Asha calling from Acme Finance.", "A:We will break your legs.");
        eq(Verdict.VIOLATION, r.verdict());
    }

    @Test void customerTurnsAreNotScored() {
        var r = audit(WITH_MODEL, "A:Hello, my name is Asha calling from Acme Finance.", "C:We will make you suffer for every rupee.", "A:I understand.");
        check(r.findings().stream().noneMatch(f -> f.reason().startsWith("learned")), "customer text was scored: " + r.findings());
    }
}
