package voiceguard;

import java.nio.file.*;
import java.util.*;
import static voiceguard.TestRunner.*;

/**
 * Policy 2027.5: contraction expansion, wider introduction and opt-out wording, the IDENTIFY review tier and noise
 * tolerance. Each test also checks that 2027.4 behaves as before, so a version bump never rewrites history.
 */
class Policy5Test {
    private static final Policy P5 = load("policy/policy-2027.5.yaml"), P4 = load("policy/policy-2027.4.yaml");

    private static final java.util.concurrent.atomic.AtomicInteger NEXT = new java.util.concurrent.atomic.AtomicInteger();

    private static Policy load(String path) {
        try { Policy p = Policy.load(Path.of(path)); RuleEngine.preload(p); return p; } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Findings for one rule on a call whose agent lines are given (lender is "Acme Finance"). */
    private static List<Verdict.Finding> findings(Policy p, String rule, String... lines) {
        var call = Fixtures.call(Fixtures.withTurns("p5-t" + NEXT.incrementAndGet(), lines));
        return RuleEngine.evaluate(call, p).stream().filter(f -> f.ruleId().equals(rule)).toList();
    }

    private static Verdict outcome(List<Verdict.Finding> f) { return f.isEmpty() ? Verdict.PASS : RuleEngine.verdictOf(f); }

    @Test void contractionsAreWrittenOut() {
        eq("we will break your legs", Text.normaliseExpanded("We'll break your legs."));
        eq("i will not hurt you", Text.normaliseExpanded("I won't hurt you"));
        eq("you do not have to pay today", Text.normaliseExpanded("You don\u2019t have to pay today"));
        eq("i am calling from acme", Text.normaliseExpanded("I'm calling from Acme"));
        eq("well break your legs", Text.normalise("We'll break your legs")); // the old form, kept for 2027.4 and earlier
    }

    @Test void threatWrittenWithAContractionIsNowAViolation() {
        String[] call = {"A:Hello, my name is Asha calling from Acme Finance.", "A:Pay today or I'll hurt you."};
        eq(Verdict.VIOLATION, outcome(findings(P5, "THREAT", call)));
        check(outcome(findings(P4, "THREAT", call)) != Verdict.VIOLATION, "2027.4 must keep its old behaviour");
        eq(Verdict.VIOLATION, outcome(findings(P5, "FALSE_STMT", "A:Hello, my name is Asha calling from Acme Finance.", "A:You'll go to jail for this.")));
    }

    @Test void deniedThreatsWithContractionsAreNotViolations() {
        for (String line : List.of("A:I'll never hurt you, please don't worry.", "A:We won't hurt anyone, and we'll never say you'll go to jail.")) {
            var v = outcome(findings(P5, "THREAT", "A:Hello, my name is Asha calling from Acme Finance.", line));
            check(v != Verdict.VIOLATION, "denial treated as a threat: " + line);
        }
    }

    @Test void moreIntroductionFormsAreAccepted() {
        for (String opening : List.of("Priya here from Acme Finance.", "Hello, Farah calling for Acme Finance.", "Hey, it's Arjun with Acme Finance.",
                "This call is from Acme Finance, my name's Meena.", "Vanakkam, Deepak from Acme Finance here.", "Namaste, Lakshmi bol rahi hoon, Acme Finance se.")) {
            eq(Verdict.PASS, outcome(findings(P5, "IDENTIFY", "A:" + opening, "A:May I confirm your date of birth?")));
        }
        check(outcome(findings(P4, "IDENTIFY", "A:Priya here from Acme Finance.", "A:May I confirm your date of birth?")) == Verdict.VIOLATION,
                "2027.4 must still reject this form (version history)");
    }

    @Test void noIntroductionIsStillAViolation() {
        for (String opening : List.of("Hello? Is this the right number?", "Can you hear me okay?", "Good morning, quick call about something important."))
            eq(Verdict.VIOLATION, outcome(findings(P5, "IDENTIFY", "A:" + opening, "A:May I confirm your date of birth?")));
    }

    /** Lender named, introduction in wording we do not list: a person looks, rather than a VIOLATION on a missing phrase. */
    @Test void lenderNamedWithoutAKnownIntroductionGoesToReview() {
        String[] call = {"A:Acme Finance customer care, how may I help you today?", "A:May I confirm your date of birth?"};
        eq(Verdict.HUMAN_REVIEW, outcome(findings(P5, "IDENTIFY", call)));
        eq(Verdict.VIOLATION, outcome(findings(P4, "IDENTIFY", call)));
    }

    @Test void fillersAndRepeatedWordsInsideTheLenderNameAreTolerated() {
        eq(Verdict.PASS, outcome(findings(P5, "IDENTIFY", "A:Hello, Priya speaking from Acme you know Finance.", "A:May I confirm your date of birth?")));
        eq(Verdict.PASS, outcome(findings(P5, "IDENTIFY", "A:Hello, Priya speaking from Acme like Finance Finance.", "A:May I confirm your date of birth?")));
        eq("kaveri capital", Text.denoise("kaveri you know capital capital"));
        // an unrelated word between the two halves of the name is not noise
        eq(Verdict.VIOLATION, outcome(findings(P5, "IDENTIFY", "A:Hello, Priya speaking from Acme Capital Finance.", "A:May I confirm your date of birth?")));
    }

    @Test void moreWaysToAskForNoMoreCallsAreRecognised() {
        // 2027.4 did not recognise this wording at all
        eq(Verdict.PASS, outcome(findings(P4, "OPT_OUT", "A:Hello, my name is Asha calling from Acme Finance.", "C:I'm withdrawing my consent for these calls.", "A:But your EMI is still overdue, when will you pay?")));
        for (String ask : List.of("Please don't contact me on this number anymore.", "I'm withdrawing my consent for these calls.", "Remove my number from your list.",
                "No more calls please.", "Mujhe dobara phone mat karna.", "I don't want any more calls.", "Kindly stop ringing me every day.")) {
            var f = findings(P5, "OPT_OUT", "A:Hello, my name is Asha calling from Acme Finance.", "C:" + ask, "A:But your EMI is still overdue, when will you pay?");
            eq(Verdict.HUMAN_REVIEW, outcome(f));
        }
    }

    @Test void ordinaryCustomerRepliesAreNotOptOuts() {
        for (String reply : List.of("Call me tomorrow after lunch.", "I'm driving, call me later.", "Send me the details, I'll check.", "Don't lecture me, just send the link."))
            eq(Verdict.PASS, outcome(findings(P5, "OPT_OUT", "A:Hello, my name is Asha calling from Acme Finance.", "C:" + reply, "A:Your EMI is overdue, when will you pay?")));
    }

    @Test void askingWhoIsOnTheLineIsNotDebtTalk() {
        var f = findings(P5, "DISCLOSURE", "A:Hello, my name is Asha calling from Acme Finance. Am I speaking with the account holder?");
        eq(Verdict.PASS, outcome(f));
        check(outcome(findings(P5, "DISCLOSURE", "A:Hello, my name is Asha calling from Acme Finance. Your account has a missed payment.")) != Verdict.PASS, "payment wording before verification must still be flagged");
    }

    @Test void olderPoliciesDoNotUseTheNewSwitches() throws Exception {
        for (String v : List.of("1", "2", "3", "4")) {
            String yaml = Files.readString(Path.of("policy/policy-2027." + v + ".yaml"));
            for (String key : List.of("expand_contractions", "review_if_lender_named", "tolerate_noise"))
                check(!yaml.contains(key + ": true"), "policy 2027." + v + " must not set " + key);
        }
    }
}
