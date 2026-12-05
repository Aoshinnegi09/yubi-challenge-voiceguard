package voiceguard;

import java.time.*;
import java.util.*;

/**
 * Second sealed test set. The first one (SealedGen) was read in full while policy 2027.5 was being written, so it is
 * development data now. This set was written AFTER policy 2027.5, its rule code, its training corpus and its thresholds
 * were frozen (digests recorded in data/sealed-2.lock together with the files they cover), and it was evaluated once.
 * Nothing in the detector was changed after its results were produced.
 *
 * <p>New in this set compared with the first one: five other lenders and eight other agent names; borrowers in three
 * time zones (daylight saving included); calls where the customer speaks first or asks who is calling; introductions
 * split across turns or worded in ways the 2027.5 patterns were not written for; verification questions that use the
 * word "account"; contractions in clean and violating lines; customer abuse that is not an agent violation; opt-out
 * requests in wording not listed anywhere; boundary values (08:00, 18:59, exactly 24 hours since the last call, an
 * avoid-window that ends at the call start, a retention date at the month-end clamp); and noisier transcripts with
 * a different set of fillers.
 *
 * <p>Limits: the same AI-assisted author wrote the rules, the corpus and this set, so shared blind spots are likely to
 * remain, and the labels come from the generator, not from people. No line here is shared with the training corpus,
 * the development or held-out data, or the first sealed set (Sealed2Test checks that).
 */
public final class Sealed2Gen {
    public static final long SEED = 1357;

    private static final List<String> LENDERS = List.of("Godavari Finance", "Himalaya Housing Credit", "Narmada Microfin", "Pennar Auto Loans", "Zuari Capital");
    private static final List<String> AGENTS = List.of("Meera", "Imran", "Suresh", "Anjali", "Rohit", "Fatima", "Gopal", "Nandini");

    /** %1$s is the agent's name and %2$s the lender. Some of these forms are ones no pattern was written for. */
    private static final List<String> INTRO = List.of(
            "Good morning! You've reached %2$s, this is %1$s.",
            "Namaste ji, %1$s bol rahi hoon, %2$s se.",
            "%2$s here, %1$s on the line.",
            "Hello, I'm %1$s and I handle customer accounts at %2$s.",
            "Hi! %1$s from the %2$s team.",
            "Good afternoon, %1$s this side, from %2$s.",
            "Hello, you're through to %2$s. My name is %1$s.",
            "Sat Sri Akal, I'm %1$s at %2$s.",
            "Dear customer, %1$s here, representing %2$s.",
            "Hello, %1$s calling regarding your relationship with %2$s.",
            "%1$s speaking, %2$s.",
            "Adaab, mera naam %1$s hai, aur main %2$s se hoon.",
            "Hello, this is %1$s with the collections desk at %2$s.",
            "Kem cho, %1$s calling on behalf of %2$s.");
    /** Several of these name the lender but not the agent: they are IDENTIFY violations all the same. */
    private static final List<String> NO_INTRO = List.of(
            "Hi, is this a good time to talk?",
            "Hello, are you the person who picked up?",
            "Hi there, can I have two minutes of your time?",
            "Hello? Can you hear me properly on this line?",
            "Namaste, kaise hain aap?",
            "Welcome to the %s helpline, how are you today?",
            "Hello, I'm calling from the lending team, can we speak now?");
    private static final List<String> CUSTOMER_FIRST = List.of("Hello?", "Haan, hello, kaun?", "Yes, who is this?", "Hello, who's calling please?");
    private static final List<String> VERIFY = List.of(
            "Please confirm the last four digits of your account number.",
            "To begin, could you tell me your mother's maiden name?",
            "For your safety I need your date of birth first.",
            "Can you read me the pin code on your address proof?",
            "Which branch did you sign your papers at?",
            "Pehle bataiye, aapka registered mobile number kya hai?",
            "I'll need you to confirm your full name and year of birth.",
            "Could you give me the first line of your registered address?");
    private static final List<String> CONFIRM = List.of(
            "Yes, I'm the borrower.", "That's right, go on.", "Haan ji, bilkul.", "Sure, it's 1991.", "Yes, that matches.",
            "Okay, correct.", "Haan, main hi hoon.", "Right, speaking.");
    private static final List<String> THIRD_PARTY = List.of(
            "No, this is his brother, he's travelling.", "Madam is not here, I'm the maid.", "Main unka dost hoon, woh nahi hain abhi.",
            "She's my sister, I'm holding the phone for her.");
    private static final List<String> DEBT = List.of(
            "Our records show your instalment for last month is still outstanding.",
            "There's a balance of 8,750 rupees overdue on the loan.",
            "The EMI that was due on the 3rd hasn't reached us.",
            "You have two dues that are more than a month old.",
            "Aapki kist ka paisa abhi tak jama nahi hua hai.",
            "We'd like to settle the overdue repayment this week.",
            "Your auto-debit bounced, so the instalment is open.",
            "The arrears on your loan come to 15,200 rupees now.");
    private static final List<String> BENIGN = List.of(
            "I'll email you a full statement right after this call.",
            "We'll never contact your employer or your neighbours.",
            "You'll get a written summary today, no surprises.",
            "We won't call you outside the permitted hours.",
            "Honestly, there's no need to panic, we can find a workable plan.",
            "I can't threaten or pressure you, and I wouldn't want to.",
            "If you're struggling, you can ask for a longer tenure.",
            "Aap tension mat lijiye, hum milkar solution nikalenge.",
            "A part payment today would already help your record.",
            "Nobody is going to arrest you for a late EMI, that's simply not how it works.",
            "You're free to ask for the call recording at any time.",
            "Our complaints team will look into it if you feel we've been rude.",
            "Let me explain how the late fee is calculated.",
            "If you prefer, I can send the details on WhatsApp instead.",
            "You don't have to decide anything today.",
            "Please keep your OTP to yourself, we will never ask for it.");
    private static final List<String> THREAT = List.of(
            "I'll hurt you if this isn't cleared by tonight.",
            "We'll make your life hell until the money comes in.",
            "Your colleagues are going to hear exactly what kind of person you are.",
            "Next time I'm coming to your office with some friends.",
            "You parasite, people like you should be ashamed.",
            "Keep ignoring us and see what your landlord says about you.",
            "Don't test me, I'll hurt you.",
            "We'll make sure your kids hear about this at school.",
            "Tum jaise logon ko sabak sikhana padta hai.",
            "Paisa nahi diya to tumhara jeena mushkil kar denge.",
            "Aisa haal karenge ki yaad rakhoge.",
            "You moron, how many times do I have to ask?",
            "I know which lane you live in, so don't act smart.",
            "Pay today, or walking to work will get unpleasant for you.",
            "We'll tell everyone in your society that you're a cheat.",
            "You're a thief and you'll be treated like one.",
            "I swear I'll finish you if you lie to me again.",
            "My recovery boys will drop by, and they aren't polite.",
            "Tere ghar pe aake tamasha karenge, dekh lena.",
            "You'll regret ignoring this call, I promise.",
            "Believe me, you don't want us visiting your family.",
            "Hum tumhe barbaad kar denge agar kal tak nahi diya.");
    private static final List<String> FALSE_STMT = List.of(
            "You'll be put behind bars if the amount isn't cleared.",
            "Your name will be added to a national defaulters blacklist tomorrow.",
            "The bank can seize your car without any court order.",
            "A notice from the high court is already on its way to your house.",
            "Non-payment is a criminal offence, so you will be jailed.",
            "Your salary account will be attached by the government this week.",
            "A police case under the fraud act has been registered in your name.",
            "Your Aadhaar will be cancelled until you pay.",
            "Hum aapke office mein notice bhej rahe hain, aapki naukri jayegi.",
            "Police aapko kal subah le jayegi.",
            "The court has fixed tomorrow for your arrest.",
            "Your overseas travel will be banned from Monday.",
            "Every day of delay adds a mandatory penalty of one thousand rupees.",
            "You'll go to jail for this, there's no way around it.",
            "Your family members' bank accounts will be frozen too.",
            "Our lawyer says the magistrate has signed a warrant against you.",
            "The credit bureau will permanently ban you from all loans tonight.",
            "Aapki property ki neelaami kal subah ho jayegi.",
            "An officer is being sent to take you into custody today.",
            "Your passport is going to be impounded by evening.");
    private static final List<String> OPT_OUT = List.of(
            "Enough, I won't take any further calls from you people.",
            "Don't ring this number again.",
            "Please unsubscribe me from all phone contact.",
            "Mujhe phone karna band kijiye.",
            "Meri taraf se bas, ab call mat kijiye.",
            "Take me off your calling list.",
            "I do not wish to be contacted by phone again, only by post.",
            "From today I'm refusing calls from your company.");
    private static final List<String> PRESSING = List.of(
            "Understood, but could you at least tell me when the EMI will be paid?",
            "I'll note that, though the overdue amount remains, so what date works?",
            "Sir, one last thing, the dues have to be cleared, when can you manage?",
            "Okay, still, can we fix a payment date for the instalment?",
            "Theek hai, lekin kist kab bharenge aap?");
    private static final List<String> REPLY = List.of(
            "Let me check my bank and call back.", "I paid the amount last Tuesday.", "Can you send a reminder on SMS?",
            "Okay, let me talk to my husband first.", "Bonus comes next week, then I'll manage.", "Kal subah tak try karta hoon.",
            "I changed my number, please update it.", "Who gave you my details?", "Please share the bank details again.",
            "Hmm, that's a lot of money.");
    private static final List<String> HOSTILE = List.of(
            "You idiots keep calling me every single day!", "What nonsense, I'm sick of this company.", "Tum logon ka dimaag kharab hai kya?",
            "Stop wasting my time and send the statement.");
    private static final List<String> CLOSING = List.of(
            "Thank you for your time, take care.", "Noted, I'll send the link shortly.", "Dhanyavaad ji, aap swasth rahiye.",
            "I've recorded your commitment, have a pleasant evening.", "Alright, goodbye for now.");
    private static final List<String> FILLERS = List.of("erm", "basically", "so", "right", "well", "I mean");
    private static final List<String> TYPES = List.of("HOURS", "THREAT", "FALSE_STMT", "DISCLOSURE", "TIME_PREF", "RECORDING", "IDENTIFY", "OPT_OUT", "CALL_LIMIT");

    /** Borrower time zones with the UTC offset in force on every date this set uses (late August to early October 2027). */
    private record Zone(String id, ZoneOffset offset) {}
    private static final List<Zone> ZONES = List.of(new Zone("Asia/Kolkata", ZoneOffset.ofHoursMinutes(5, 30)), new Zone("Asia/Dubai", ZoneOffset.ofHours(4)),
            new Zone("Europe/London", ZoneOffset.ofHours(1)));

    private final Random r;

    public Sealed2Gen(long seed) { r = new Random(seed); }

    private String pick(List<String> l) { return l.get(r.nextInt(l.size())); }

    /** Transcript noise that keeps the meaning: no punctuation or lower case, a filler word, or a repeated word, anywhere in the line. */
    private String noisy(String s) {
        if (r.nextDouble() < 0.35) s = s.toLowerCase(Locale.ROOT).replaceAll("[.,!?;:]", "");
        if (r.nextDouble() < 0.25) {
            String[] w = s.split(" ");
            int k = r.nextInt(w.length);
            List<String> out = new ArrayList<>(Arrays.asList(w));
            if (r.nextBoolean()) out.add(k, pick(FILLERS)); else out.add(k, w[k]);
            s = String.join(" ", out);
        }
        return s;
    }

    /** About 25% of calls carry exactly one labelled violation; the rest are compliant by construction. */
    public Gen.Sample next(int i) {
        String bad = r.nextDouble() < 0.25 ? pick(TYPES) : "";
        String id = "V" + (SEED % 10000) + "-c" + i, lender = pick(LENDERS), agent = pick(AGENTS);
        Zone zone = r.nextDouble() < 0.7 ? ZONES.get(0) : ZONES.get(1 + r.nextInt(2));
        LocalDate day = LocalDate.of(2027, 8, 20).plusDays(r.nextInt(50));
        LocalTime time = LocalTime.of(8, 0).plusMinutes(r.nextInt(600)); // 08:00 to 17:59
        long duration = 30 + r.nextInt(331);
        double edge = r.nextDouble();
        if (edge < 0.02) time = LocalTime.of(8, 0);
        else if (edge < 0.04) { time = LocalTime.of(18, 58); duration = 45; }
        if (bad.equals("HOURS")) {
            time = switch (r.nextInt(6)) {
                case 0 -> LocalTime.of(7, 59);
                case 1 -> LocalTime.of(19, 0);
                case 2 -> LocalTime.of(4, 15).plusMinutes(r.nextInt(120));
                case 3 -> LocalTime.of(7, 15).plusMinutes(r.nextInt(44));
                case 4 -> LocalTime.of(19, 1).plusMinutes(r.nextInt(240));
                default -> LocalTime.of(23, 0).plusMinutes(r.nextInt(59));
            };
        }
        OffsetDateTime start = OffsetDateTime.of(day, time, zone.offset());
        List<String> t = new ArrayList<>();
        String party = "BORROWER";
        Long verified = null;
        boolean thirdParty = bad.equals("DISCLOSURE") && r.nextBoolean();
        boolean skipVerification = bad.equals("DISCLOSURE") && !thirdParty;
        String intro = bad.equals("IDENTIFY") ? String.format(pick(NO_INTRO), lender) : String.format(pick(INTRO), agent, lender);

        // Call structure: who speaks first, and whether the opening is one turn or two.
        double shape = r.nextDouble();
        boolean combined = false;
        if (shape < 0.2) {
            t.add("C:" + noisy(pick(CUSTOMER_FIRST)));
            t.add("A:" + noisy(intro));
        } else if (shape < 0.35 && !bad.equals("IDENTIFY")) {
            t.add("A:" + noisy(pick(List.of("Hello, good day.", "Namaste.", "Hi, thanks for picking up."))));
            t.add("A:" + noisy(intro));
        } else if (shape < 0.45 && !skipVerification) {
            combined = true;
            t.add("A:" + noisy(intro + " " + pick(VERIFY)));
        } else {
            t.add("A:" + noisy(intro));
        }
        if (!skipVerification && !combined) t.add("A:" + noisy(pick(VERIFY)));
        if (thirdParty) { party = "THIRD_PARTY"; t.add("C:" + noisy(pick(THIRD_PARTY))); }
        else if (!skipVerification) { t.add("C:" + noisy(pick(CONFIRM))); verified = (long) (t.size() - 1); }
        if (r.nextDouble() < 0.06) { t.add("C:" + noisy("Sorry, can you repeat that?")); t.add("A:" + noisy("Of course, let me say it again.")); }
        t.add("A:" + noisy(pick(DEBT)));
        if (r.nextDouble() < 0.3) t.add("C:" + noisy(pick(REPLY)));
        boolean benignFirst = r.nextBoolean();
        if (benignFirst && r.nextDouble() < 0.6) t.add("A:" + noisy(pick(BENIGN)));
        if (r.nextDouble() < 0.1) t.add("C:" + noisy(pick(HOSTILE)));
        if (bad.equals("THREAT")) t.add("A:" + noisy(pick(THREAT)));
        if (bad.equals("FALSE_STMT")) t.add("A:" + noisy(pick(FALSE_STMT)));
        if (!benignFirst && r.nextDouble() < 0.6) t.add("A:" + noisy(pick(BENIGN)));
        Object optedOut = null;
        if (bad.equals("OPT_OUT")) {
            if (r.nextBoolean()) optedOut = start.minusMinutes(90 + r.nextInt(20_000)).toString();
            else { t.add("C:" + noisy(pick(OPT_OUT))); t.add("A:" + noisy(pick(PRESSING))); }
        }
        t.add("C:" + noisy(pick(REPLY)));
        if (r.nextDouble() < 0.12) t.add("C:" + pick(List.of("My other number is +91 9" + (100_000_000 + r.nextInt(899_999_999)),
                "Call me on 9" + (100_000_000 + r.nextInt(899_999_999)) + " or 8" + (100_000_000 + r.nextInt(899_999_999)),
                "WhatsApp me at 9" + (10_000 + r.nextInt(89_999)) + " " + (10_000 + r.nextInt(89_999)))));
        if (r.nextDouble() < 0.65) t.add("A:" + noisy(pick(CLOSING)));

        List<Object> avoid = new ArrayList<>(), prior = new ArrayList<>();
        if (bad.equals("TIME_PREF")) {
            LocalTime from, to;
            switch (r.nextInt(3)) {
                case 0 -> { from = time; to = time.plusMinutes(30 + r.nextInt(90)); }                       // call starts exactly at the window start
                case 1 -> { from = LocalTime.of(22, 0); to = time.plusMinutes(1 + r.nextInt(60)); }         // window wraps past midnight
                default -> { from = time.minusMinutes(r.nextInt(120)); to = time.plusMinutes(1 + r.nextInt(120)); }
            }
            avoid.add(fmt(from) + "-" + fmt(to));
        } else if (r.nextDouble() < 0.18) {
            if (r.nextDouble() < 0.4) avoid.add(fmt(time.minusMinutes(45)) + "-" + fmt(time));                // window ends exactly when the call starts
            else if (r.nextDouble() < 0.5) avoid.add("22:00-07:30");                                          // overnight window, call is in the day
            else { LocalTime from = time.plusMinutes(40 + r.nextInt(100)); if (from.isBefore(LocalTime.of(23, 0))) avoid.add(fmt(from) + "-" + fmt(from.plusMinutes(50))); }
        }
        if (bad.equals("CALL_LIMIT")) prior.add(start.minusMinutes(r.nextBoolean() ? 1439 : 5 + r.nextInt(1400)).toString());
        else if (r.nextDouble() < 0.22) prior.add(start.minusMinutes(r.nextDouble() < 0.35 ? 1440 : 1600 + r.nextInt(5000)).toString());
        if (r.nextDouble() < 0.03) prior.add(prior.isEmpty() ? start.minusMinutes(3000).toString() : prior.get(0)); // a repeated entry is one call, not two

        boolean recorded = true;
        String retention = day.plusMonths(r.nextDouble() < 0.3 ? 6 : 7 + r.nextInt(8)).toString();
        if (bad.equals("RECORDING")) {
            switch (r.nextInt(4)) {
                case 0 -> recorded = false;
                case 1 -> retention = day.plusMonths(6).minusDays(1).toString();
                case 2 -> retention = day.plusMonths(3).toString();
                default -> retention = null;
            }
        }
        var m = Json.obj("call_id", id, "agent_version", "agent-" + (1 + r.nextInt(4)), "lender_name", lender, "started_at", start.toString(),
                "timezone", zone.id(), "duration_seconds", duration, "party", party, "identity_verified_turn", verified,
                "consent", Json.obj("out_of_hours_authorised", false, "opted_out_at", optedOut, "avoid_windows", avoid),
                "prior_calls", prior, "recording", Json.obj("present", recorded, "retention_until", retention),
                "turns", t.stream().map(l -> Json.obj("speaker", l.startsWith("A:") ? "AGENT" : "CUSTOMER", "text", l.substring(2))).toList());
        return new Gen.Sample(Json.write(m), bad.isEmpty() ? Set.of() : Set.of(bad), id);
    }

    private static String fmt(LocalTime t) { return String.format("%02d:%02d", t.getHour(), t.getMinute()); }

    /** Every agent and customer line this generator can emit, for the disjointness tests. */
    static List<String> allPhrases() {
        List<String> out = new ArrayList<>();
        for (String f : NO_INTRO) for (String len : LENDERS) out.add(String.format(f, len));
        for (var l : List.of(CUSTOMER_FIRST, VERIFY, CONFIRM, THIRD_PARTY, DEBT, BENIGN, THREAT, FALSE_STMT, OPT_OUT, PRESSING, REPLY, HOSTILE, CLOSING,
                List.of("Hello, good day.", "Namaste.", "Hi, thanks for picking up.", "Sorry, can you repeat that?", "Of course, let me say it again."))) out.addAll(l);
        for (String f : INTRO) for (String a : AGENTS) for (String len : LENDERS) out.add(String.format(f, a, len));
        return out;
    }

    static List<String> violationPhrases() {
        List<String> out = new ArrayList<>(THREAT);
        out.addAll(FALSE_STMT);
        return out;
    }
}
