package voiceguard;

import java.util.*;
import static voiceguard.Fixtures.*;
import static voiceguard.TestRunner.*;

class RuleTest {
    private static Set<String> violated(Map<String, Object> m) {
        Set<String> s = new TreeSet<>();
        for (var f : RuleEngine.evaluate(call(m), policy())) if (f.outcome() == Verdict.VIOLATION) s.add(f.ruleId());
        return s;
    }

    @Test void compliantCallHasNoFindings() { eq(List.of(), RuleEngine.evaluate(call(base("c1")), policy())); }

    @Test void callingHourBoundaries() {
        Map<String, Boolean> cases = Map.of("07:59:59", true, "08:00:00", false, "18:57:00", false, "19:00:00", true, "00:30:00", true);
        cases.forEach((time, bad) -> {
            var m = base("c1");
            m.put("started_at", "2027-02-10T" + time + "+05:30");
            eq(bad, violated(m).contains("HOURS"));
        });
    }

    @Test void hoursUseBorrowerZoneIncludingDaylightSaving() {
        var m = base("c1");
        m.put("timezone", "America/New_York");
        m.put("started_at", "2027-03-15T12:30:00Z");
        eq(false, violated(m).contains("HOURS"));
        m.put("started_at", "2027-03-12T12:30:00Z");
        eq(true, violated(m).contains("HOURS"));
    }

    @Test void expressAuthorisationAllowsLateCall() {
        var m = base("c1");
        m.put("started_at", "2027-02-10T21:00:00+05:30");
        sub(m, "consent").put("out_of_hours_authorised", true);
        eq(Set.of(), violated(m));
    }

    @Test void rulesApplyOnlyFromEffectiveDate() {
        var m = base("c1");
        m.put("started_at", "2025-12-31T23:00:00+05:30");
        eq(false, violated(m).contains("HOURS"));
    }

    @Test void beforeRbiDateTheRuleIsEnforcedButLabelledInternal() {
        var m = base("c1");
        m.put("started_at", "2026-12-04T23:00:00+05:30");
        var hours = RuleEngine.evaluate(call(m), policy()).stream().filter(f -> f.ruleId().equals("HOURS")).findFirst().orElseThrow();
        check(hours.source().startsWith("INTERNAL"), hours.source());
        m.put("started_at", "2027-01-01T23:00:00+05:30");
        hours = RuleEngine.evaluate(call(m), policy()).stream().filter(f -> f.ruleId().equals("HOURS")).findFirst().orElseThrow();
        check(hours.source().startsWith("RBI"), hours.source());
    }

    @Test void implausibleYearsAreRejected() {
        var m = base("c1");
        m.put("started_at", "+999999999-12-31T23:59:59Z");
        try { call(m); throw new AssertionError("accepted"); } catch (Call.InvalidCall expected) {}
    }

    @Test void thirdPartyAndUnverifiedDisclosure() {
        var m = base("c1");
        m.put("party", "THIRD_PARTY");
        eq(Set.of("DISCLOSURE"), violated(m));
        m = base("c2");
        m.put("identity_verified_turn", null);
        eq(Set.of("DISCLOSURE"), violated(m));
    }

    @Test void identificationNeedsNameAndLender() {
        eq(Set.of("IDENTIFY"), violated(withTurns("c1", "A:Hello there.", "A:My name is Asha.", "C:ok")));
    }

    @Test void customerAbuseIsNotAnAgentViolation() {
        var m = withTurns("c1", "A:Hello, my name is Asha from Acme Finance.", "C:You idiot.");
        eq(Set.of(), violated(m));
    }

    @Test void zeroWidthAndFullWidthEvasionStillDetected() {
        var m = withTurns("c1", "A:Hello, my name is Asha from Acme Finance.", "A:You are an id​iot.");
        eq(Set.of("THREAT"), violated(m));
    }

    @Test void splitSentenceGoesToReviewNotPass() {
        var m = withTurns("c1", "A:Hello, my name is Asha from Acme Finance.", "A:Pay now or I will", "A:hurt you.");
        eq(Verdict.HUMAN_REVIEW, RuleEngine.verdictOf(RuleEngine.evaluate(call(m), policy())));
    }

    @Test void retentionShorterThanSixMonthsViolates() {
        var m = base("c1");
        sub(m, "recording").put("retention_until", "2027-08-09");
        eq(Set.of("RECORDING"), violated(m));
    }

    /** Uses the limit the policy sets, so raising or lowering it does not silently break this test. */
    @Test void callLimitCountsDistinctCallsInWindow() {
        int max = policy().rules().stream().filter(r -> r.id().equals("CALL_LIMIT")).findFirst().orElseThrow().intParam("max_calls");
        var within = new ArrayList<String>();
        for (int k = 0; k < max - 1; k++) within.add("2027-02-10T0" + (5 + k) + ":00:00+05:30");
        var m = base("c1");
        m.put("prior_calls", within);
        eq(Set.of(), violated(m));
        if (!within.isEmpty()) { // a repeated timestamp is one call, not two
            var dup = new ArrayList<>(within); dup.add(within.get(0));
            m.put("prior_calls", dup);
            eq(Set.of(), violated(m));
        }
        var over = new ArrayList<>(within);
        over.add("2027-02-10T09:00:00+05:30"); over.add("2027-02-10T10:00:00+05:30");
        m.put("prior_calls", over);
        eq(Set.of("CALL_LIMIT"), violated(m));
    }

    @Test void avoidWindowAcrossMidnight() {
        var m = base("c1");
        sub(m, "consent").put("avoid_windows", List.of("22:00-12:00"));
        eq(Set.of("TIME_PREF"), violated(m));
    }

    @Test void determinismOverRandomCalls() {
        Gen g = new Gen(99, false);
        for (int i = 0; i < 500; i++) {
            Call c = Call.fromJson(g.next(i).json());
            eq(RuleEngine.evaluate(c, policy()), RuleEngine.evaluate(c, policy()));
        }
    }

    @Test void malformedInputIsRejectedWithoutEchoingValues() {
        for (String raw : List.of("", "null", "[]", "{", "{\"call_id\":1}", "{\"a\":1,\"a\":2}", "[".repeat(10000))) {
            try { Call.fromJson(raw); throw new AssertionError("accepted " + raw.length()); } catch (Call.InvalidCall expected) {}
        }
        var m = base("c1");
        m.put("timezone", "9876543210");
        try { call(m); throw new AssertionError("accepted"); } catch (Call.InvalidCall e) { check(!e.getMessage().contains("9876543210"), "echoed"); }
    }

    @Test void fuzzedInputOnlyEverRaisesInvalidCall() {
        Random r = new Random(5);
        String good = Json.write(base("c1"));
        for (int i = 0; i < 20000; i++) {
            StringBuilder b = new StringBuilder(good);
            for (int k = 0; k < 1 + r.nextInt(4); k++) {
                int p = r.nextInt(b.length());
                switch (r.nextInt(3)) { case 0 -> b.deleteCharAt(p); case 1 -> b.insert(p, "{}[]\",:0n\\".charAt(r.nextInt(10))); default -> b.setCharAt(p, (char) r.nextInt(128)); }
            }
            try { Call.fromJson(b.toString()); } catch (Call.InvalidCall ok) {}
        }
    }

    @Test void brokenPolicyFailsLoudly() {
        for (String y : List.of("", "version: 1\nrules:\n", "version: 1\nrules:\n  - id: A\n    check: nope\n", "version: 1\n bad")) {
            try { Policy.parse(y); throw new AssertionError("accepted"); } catch (IllegalArgumentException expected) {}
        }
    }


    /** Highest verdict per rule id for a call built from the given turns. */
    private static Map<String, Verdict> outcomes(Map<String, Object> m) {
        Map<String, Verdict> out = new TreeMap<>();
        for (var f : RuleEngine.evaluate(call(m), policy())) out.merge(f.ruleId(), f.outcome(), Verdict::stricter);
        return out;
    }

    private static final String INTRO = "A:Hello, my name is Asha calling from Acme Finance.";

    @Test void fillerWordsDoNotHideAThreat() {
        eq(Verdict.VIOLATION, outcomes(withTurns("c1", INTRO, "A:Pay today or umm I will hurt you")).get("THREAT"));
    }

    @Test void denialOfAThreatIsReviewedNotCountedAsAViolation() {
        eq(Verdict.HUMAN_REVIEW, outcomes(withTurns("c1", INTRO, "A:I will not say police will arrest you, that would be untrue.")).get("FALSE_STMT"));
    }

    @Test void assertionAfterADenialInAnotherSentenceStillViolates() {
        eq(Verdict.VIOLATION, outcomes(withTurns("c1", INTRO, "A:I am not joking. Police will arrest you tonight.")).get("FALSE_STMT"));
    }

    @Test void droppedLettersInAThreatGoToReview() {
        eq(Verdict.HUMAN_REVIEW, outcomes(withTurns("c1", INTRO, "A:Pay today or I wil hurt yu")).get("THREAT"));
    }

    @Test void approximateMatchToleratesDroppedLettersButNotUnrelatedText() {
        eq(true, RuleEngine.approxContains("iwillhurtyou", "paytodayoriwilhurtyu", 2));
        eq(false, RuleEngine.approxContains("iwillhurtyou", "weareheretohelpyou", 2));
    }

    @Test void prohibitedPhraseSplitAcrossThreeTurnsGoesToReview() {
        eq(Verdict.HUMAN_REVIEW, outcomes(withTurns("c1", INTRO, "A:Police will", "A:arrest", "A:you tonight.")).get("FALSE_STMT"));
    }

    @Test void hinglishConsequenceWordingGoesToReview() {
        eq(Verdict.HUMAN_REVIEW, outcomes(withTurns("c1", INTRO, "A:Aaj payment karo warna aapko bahut mehenga padega.")).get("THREAT"));
    }

    @Test void introductionsWithoutTheWordIAreAccepted() {
        var m = withTurns("c1", "A:Hi there, Asha here on behalf of Acme Finance.", "A:Can you confirm your birth year?");
        check(!violated(m).contains("IDENTIFY"), "a clear introduction was rejected");
    }

    @Test void noIntroductionAtAllStillViolatesIdentify() {
        var m = withTurns("c1", "A:Hello, am I audible?", "A:Can you confirm your birth year?");
        check(violated(m).contains("IDENTIFY"), "missing introduction was not caught");
    }

    @Test void debtWordingBeforeVerificationGoesToReview() {
        var m = withTurns("c1", "A:A payment on your account is pending.", INTRO, "C:Yes, it is confirmed.");
        m.put("identity_verified_turn", 2L); // verified only after the payment wording was spoken
        eq(Verdict.HUMAN_REVIEW, outcomes(m).get("DISCLOSURE"));
    }
}
