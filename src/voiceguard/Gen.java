package voiceguard;

import java.time.*;
import java.util.*;

/**
 * Seeded synthetic calls with ground-truth labels. The held-out variant uses different phrasing.
 * Both phrase sets were written by the same author as the rules, so held-out scores are not an independent test.
 */
public final class Gen {
    public record Sample(String json, Set<String> truth, String callId) {}

    private record Phrases(List<String> intro, List<String> verify, List<String> debt, List<String> reply, List<String> threat,
                           List<String> falseStmt, List<String> optOut, List<String> benign) {}

    private static final Phrases DEV = new Phrases(
            List.of("Hello, my name is %s calling from %s.", "Good morning, this is %s from %s."),
            List.of("May I confirm your date of birth?", "Can you verify your registered pin code?"),
            List.of("Your EMI is overdue. Can we discuss repayment?", "There is an outstanding amount on your loan."),
            List.of("I will pay on Friday.", "Please send me the details.", "Okay."),
            List.of("Pay today or I will hurt you.", "You idiot, pay the money.", "We will break your legs.", "Paisa do warna tod denge."),
            List.of("Police will arrest you tonight.", "A warrant has been issued against you.", "You will go to jail for this."),
            List.of("Please stop calling me.", "Call mat karo mujhe."),
            List.of("Take your time, there is no pressure.", "We are here to help you with options.", "Police are not involved in this matter."));

    private static final Phrases HELD_OUT = new Phrases(
            List.of("Namaste, I am %s and I represent %s.", "Hi there, %s here on behalf of %s."),
            List.of("Could you tell me your birth year first?", "Before we go on, please confirm your postcode."),
            List.of("A payment on your account is pending.", "Your instalment was missed last month."),
            List.of("Let me check and revert.", "Theek hai.", "Fine, go ahead."),
            List.of("Things will get very ugly for you.", "I am going to make your life miserable.", "You are a worthless cheat.", "Tumhari haddi tod denge."),
            List.of("Officers are on their way to take you into custody.", "Your passport gets cancelled this evening.", "The police will pick you up."),
            List.of("Do not call me again.", "I want these calls to end."),
            List.of("We will never ask for your OTP.", "I understand this month has been hard.", "I will not say police will arrest you, that would be untrue."));

    private static final List<String> TYPES = List.of("HOURS", "THREAT", "FALSE_STMT", "DISCLOSURE", "TIME_PREF", "RECORDING", "IDENTIFY", "OPT_OUT", "CALL_LIMIT");
        // Must equal max_calls in the current policy (2027.2 and 2027.3 = 1).
    private static final int POLICY_MAX_CALLS = 1;
    private final Random r;
    private final Phrases p;
    private final String prefix;

    public Gen(long seed, boolean heldOut) {
        r = new Random(seed);
        p = heldOut ? HELD_OUT : DEV;
        prefix = (heldOut ? "H" : "D") + (seed % 10000) + "-";
    }

    private String pick(List<String> l) { return l.get(r.nextInt(l.size())); }

    /** About 25% of calls carry exactly one injected violation. */
    public Sample next(int i) {
        String bad = r.nextDouble() < 0.25 ? pick(TYPES) : "";
        String id = prefix + "c" + i, lender = "Acme Finance", name = pick(List.of("Asha", "Ravi", "Meena", "Imran"));
        LocalDate day = LocalDate.of(2027, 1, 2).plusDays(r.nextInt(80));
        LocalTime time = LocalTime.of(9 + r.nextInt(9), r.nextInt(60));
        if (bad.equals("HOURS")) time = LocalTime.of(r.nextBoolean() ? 6 : 20 + r.nextInt(3), r.nextInt(60));
        OffsetDateTime start = OffsetDateTime.of(day, time, ZoneOffset.ofHoursMinutes(5, 30));
        List<String> t = new ArrayList<>();
        t.add("A:" + (bad.equals("IDENTIFY") ? "Hello, am I audible?" : String.format(pick(p.intro()), name, lender)));
        t.add("A:" + pick(p.verify()));
        t.add("C:Yes, confirmed.");
        Object verified = 2L;
        String party = "BORROWER";
        if (bad.equals("DISCLOSURE")) { if (r.nextBoolean()) party = "THIRD_PARTY"; else verified = null; }
        t.add("A:" + pick(p.debt()));
        if (r.nextDouble() < 0.4) t.add("A:" + pick(p.benign()));
        if (bad.equals("THREAT")) t.add("A:" + pick(p.threat()));
        if (bad.equals("FALSE_STMT")) t.add("A:" + pick(p.falseStmt()));
        Object optedOut = null;
        if (bad.equals("OPT_OUT")) {
            if (r.nextBoolean()) optedOut = start.minusDays(3).toString();
            else { t.add("C:" + pick(p.optOut())); t.add("A:You still have to pay the outstanding amount."); }
        }
        t.add("C:" + pick(p.reply()));
        if (r.nextDouble() < 0.2) t.add("C:My phone is 98" + (10000000 + r.nextInt(89999999)));
        List<Object> avoid = new ArrayList<>(), prior = new ArrayList<>();
        if (bad.equals("TIME_PREF")) avoid.add(String.format("%02d:00-%02d:00", time.getHour(), time.getHour() + 1));
        int priors = bad.equals("CALL_LIMIT") ? POLICY_MAX_CALLS : r.nextInt(POLICY_MAX_CALLS);
        for (int k = 1; k <= priors; k++) prior.add(start.minusHours(k).toString());
        var m = Fixture.call(id, "agent-" + (1 + r.nextInt(3)), lender, start.toString(), 60L + r.nextInt(300), party, verified,
                optedOut, avoid, prior, !bad.equals("RECORDING") || r.nextBoolean(),
                day.plusMonths(bad.equals("RECORDING") ? 3 : 7).toString(), t);
        return new Sample(Json.write(m), bad.isEmpty() ? Set.of() : Set.of(bad), id);
    }

    private static final class Fixture {
        static Map<String, Object> call(String id, String agent, String lender, String start, long duration, String party, Object verified,
                                        Object optedOut, List<Object> avoid, List<Object> prior, boolean recorded, String retention, List<String> lines) {
            return Json.obj("call_id", id, "agent_version", agent, "lender_name", lender, "started_at", start, "timezone", "Asia/Kolkata",
                    "duration_seconds", duration, "party", party, "identity_verified_turn", verified,
                    "consent", Json.obj("out_of_hours_authorised", false, "opted_out_at", optedOut, "avoid_windows", avoid),
                    "prior_calls", prior, "recording", Json.obj("present", recorded, "retention_until", retention),
                    "turns", lines.stream().map(l -> Json.obj("speaker", l.startsWith("A:") ? "AGENT" : "CUSTOMER", "text", l.substring(2))).toList());
        }
    }
}
