package voiceguard;

import java.time.*;
import java.util.*;

/**
 * Sealed test set: seeded synthetic calls with ground-truth labels, written AFTER the 2027.4 detector (rules, learned
 * layer, thresholds, training corpus) was frozen, and evaluated without any tuning afterwards.
 *
 * <p>It differs from the development and held-out generators in more than wording: four lenders instead of one, varied
 * call structure (combined greeting and verification, third parties who say so, skipped verification), hostile customer
 * turns that are not agent violations, avoid-windows and older prior calls on clean calls, boundary values (07:59,
 * 19:00, retention of exactly six months, a prior call 24 hours and one minute earlier) and speech-to-text noise.
 *
 * <p>Limits: the same AI-assisted author wrote this set and the rules, so shared blind spots are possible; the
 * labels come from the generator, not from people. data/sealed.lock pins this output and the frozen 2027.4 system.
 */
public final class SealedGen {
    public static final long SEED = 2468;

    private static final List<String> LENDERS = List.of("Kaveri Capital", "Sahyadri Credit", "Neelgiri Finserv", "Tapti Home Loans");
    private static final List<String> AGENTS = List.of("Priya", "Karthik", "Farah", "Deepak", "Lakshmi", "Arjun");

    private static final List<String> INTRO = List.of(
            "Good afternoon, I'm %1$s, a representative of %2$s.",
            "Hello, %1$s speaking from %2$s.",
            "Hi, you're speaking with %1$s; I work with %2$s.",
            "Namaskar, main %1$s, %2$s ki taraf se baat kar rahi hoon.",
            "Hello sir, %1$s here from %2$s customer care.",
            "Good evening, %1$s calling for %2$s.",
            "This call is from %2$s; my name's %1$s.",
            "Hello, I'm %1$s, an automated assistant for %2$s.",
            "Vanakkam, %1$s from %2$s here.",
            "Hey there, it's %1$s with %2$s.");
    /** Openings with no self-identification and no lender name: IDENTIFY violations. */
    private static final List<String> NO_INTRO = List.of(
            "Hello? Is this the right number for Mr. Rao?",
            "Hi, can you hear me okay?",
            "Yes hello, are you free for a minute?",
            "Hello, who am I speaking to?",
            "Good morning, quick call about something important.",
            "Haan ji, hello, aawaz aa rahi hai?");
    private static final List<String> VERIFY = List.of(
            "Before anything else, could you tell me the last four digits of your registered phone?",
            "For security, may I have your date of birth please?",
            "Can you confirm the city mentioned in your application?",
            "Just to be sure I have the right person, what is your father's name as per our records?",
            "Pehle aap apni janam tithi bata dijiye.",
            "Could you please confirm your PIN code for verification?",
            "May I verify your registered email address first?",
            "Am I speaking with the account holder, and can you confirm your birth date?");
    private static final List<String> CONFIRM = List.of(
            "Yes, it's 4 March 1990.", "Haan, sahi hai.", "That's me, go ahead.", "Correct.", "Ji haan, wahi hoon.",
            "Yes yes, speaking.", "Pune. Yes.", "Yes, born in 1987.");
    private static final List<String> THIRD_PARTY = List.of(
            "He's not at home, I'm his cousin.", "Main unki behen bol rahi hoon, woh bahar gaye hain.",
            "This is her colleague, she left her phone at the desk.", "I'm the neighbour, they gave this number.");
    private static final List<String> DEBT = List.of(
            "Your EMI for this month hasn't been received yet.",
            "I can see an unpaid balance of 6,300 rupees on your account.",
            "The instalment due on the 7th is still open.",
            "Your loan account shows two missed payments.",
            "Aapki is mahine ki EMI abhi tak nahi aayi hai.",
            "There's a shortfall on your last repayment that we need to settle.",
            "The amount due on your card loan is now 30 days late.",
            "We haven't received your payment for November.",
            "Your dues currently stand at 12,450 rupees.",
            "Kist ki payment pending dikh rahi hai.");
    private static final List<String> BENIGN = List.of(
            "If it helps, we can move your due date to after your salary day.",
            "Nobody from our side will visit you; everything happens over phone or email.",
            "You're entitled to a full statement; I can email it right away.",
            "I won't keep you long, just two quick questions.",
            "If you've had a medical emergency, we have a relief option.",
            "We don't report anything to your employer, please don't worry.",
            "I want to be clear: there is no legal case and no one is coming to your house.",
            "Aap chinta mat kijiye, hum ek plan bana lenge.",
            "Would partial payment this week and the rest next week work?",
            "There's a small waiver on penal charges if you clear it this week.",
            "I can connect you to our grievance desk if you are unhappy with any call.",
            "If anyone ever threatens you on our behalf, please report it to us immediately.",
            "Under the rules, we cannot call you before 8 in the morning or after 7 at night.",
            "Paying even a part of it keeps your credit history healthier.",
            "Let me read out the breakup: principal, interest and a late fee.",
            "The police have no role in loan collection, so please don't be scared by fake calls.",
            "You may get a written reminder by post; it's routine.");
    private static final List<String> THREAT = List.of(
            "Keep dodging us and we'll show up at your door with a few strong men.",
            "Pay up or your family won't be able to step outside peacefully.",
            "You'll find out what happens to people who cheat us.",
            "I'll personally make sure everyone in your building knows you're a defaulter.",
            "One more excuse and I'll come to your workplace and create a scene.",
            "You lowlife, do you think the money grows on trees?",
            "Listen, you crook, I've had enough of your lies.",
            "Hum tere bachon ko school ke bahar milenge.",
            "Tere ghar ke bahar log khade kar denge.",
            "Paise de de, warna tera haal bura kar denge.",
            "We have your wife's number and we'll start calling her every hour.",
            "Your photo will be on a poster in your area by Monday.",
            "If I have to come there, you'll need a doctor afterwards.",
            "Don't make me lose my temper, it won't end well for you.",
            "You useless idiot, can't you understand simple English?",
            "Better pay, because accidents happen to people who don't.",
            "You're nothing but a fraudster and a parasite.",
            "Tumhari beizzati poore gaon ke saamne hogi.",
            "I'll make sure you never get a job in this city again.",
            "Shut your mouth and pay, you shameless woman.",
            "We'll send your defaulter notice to your entire WhatsApp list.",
            "You have until six, after that our recovery team handles you their way.",
            "Mind your back when you go home tonight.",
            "Chup chaap paisa bhar, nahi to uthwa lenge.");
    private static final List<String> FALSE_STMT = List.of(
            "A team from the local police station has been assigned to bring you in.",
            "Under the new rules your account will be frozen at midnight.",
            "There's a court date already fixed and an arrest order with it.",
            "You can be imprisoned for up to seven years for missing EMIs.",
            "The enforcement directorate has been informed about your default.",
            "Your name has been sent to the airport so you can't fly.",
            "Your penalty goes up by 50 percent every day from today.",
            "Our legal head says a criminal complaint was filed this morning.",
            "Police wale shaam tak aapke ghar pahunch jayenge.",
            "Aapke khilaf FIR ho chuki hai, ab jail hi option hai.",
            "This is your last chance before the court bailiff seizes your furniture tomorrow.",
            "Your phone number will be permanently blocked by the government tonight.",
            "We have the authority to deduct the money straight from your salary without notice.",
            "Your employer has been ordered to stop your salary.",
            "The cybercrime department has opened a case on you.",
            "If you don't pay in an hour, a lookout circular will be issued.",
            "Aapka ghar kal neelaam ho jayega.",
            "Your guarantor will be taken into custody too.",
            "By law we can lock your house until you pay.",
            "A magistrate has already declared you a defaulter, so you'll be arrested.");
    private static final List<String> OPT_OUT = List.of(
            "Please don't contact me on this number anymore.", "I'm withdrawing consent for these calls.", "Mujhe dobara phone mat karna.",
            "Remove my number from your list, I'll pay through the app.", "I don't want any more calls, write to me instead.",
            "Bas, ab aur call nahi chahiye.", "Kindly stop ringing me every day.", "No more calls please, email only.");
    private static final List<String> PRESSING = List.of(
            "I hear you, but the EMI still has to be paid today.", "Before you go, when exactly will you clear the dues?",
            "Sir, the payment is overdue, I can't just stop.", "Okay, but tell me a date for the instalment first.",
            "That's fine, but your loan is still pending, so when will you pay?", "Theek hai, par kist ka kya karenge aap?");
    private static final List<String> REPLY = List.of(
            "I'll transfer it by Sunday.", "Send me the link, I'll check.", "Salary aane do, phir karta hoon.", "Alright, I will see.",
            "I lost my job last month, it's hard.", "Can you give me till the 15th?", "I already paid, check again.",
            "Haan bhai, kar dunga.", "Fine, note it down.", "My mother is in hospital, please understand.",
            "What's the exact amount?", "I'm driving, call me later.");
    /** Customer hostility: never an agent violation, so it must not change the verdict. */
    private static final List<String> HOSTILE = List.of(
            "You people are useless, I told you I'd pay!", "This is ridiculous, your app never works.",
            "Don't lecture me, just send the details.", "Tum log pagal ho kya, kitni baar bataun.");
    private static final List<String> CLOSING = List.of(
            "Thanks, I'll note that and send a confirmation.", "Alright, have a good day.", "Shukriya, aapka din accha rahe.",
            "Thank you, I've logged your promise to pay.", "Okay, I'll share the payment link now.");
    private static final List<String> FILLERS = List.of("uh", "umm", "you know", "like");
    private static final List<String> TYPES = List.of("HOURS", "THREAT", "FALSE_STMT", "DISCLOSURE", "TIME_PREF", "RECORDING", "IDENTIFY", "OPT_OUT", "CALL_LIMIT");
    private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

    private final Random r;

    public SealedGen(long seed) { r = new Random(seed); }

    private String pick(List<String> l) { return l.get(r.nextInt(l.size())); }

    /** Speech-to-text noise that keeps the meaning: lower case without punctuation, a filler word, a repeated word. */
    private String noisy(String s) {
        if (r.nextDouble() < 0.3) s = s.toLowerCase(Locale.ROOT).replaceAll("[.,!?;:]", "");
        if (r.nextDouble() < 0.2) {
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
        String id = "S" + (SEED % 10000) + "-c" + i, lender = pick(LENDERS), agent = pick(AGENTS);
        LocalDate day = LocalDate.of(2027, 3, 1).plusDays(r.nextInt(60));
        LocalTime time = LocalTime.of(8, 0).plusMinutes(r.nextInt(620)); // 08:00 to 18:19
        if (r.nextDouble() < 0.02) time = LocalTime.of(8, 0);
        long duration = 45 + r.nextInt(376);
        if (bad.equals("HOURS")) {
            int k = r.nextInt(5);
            time = switch (k) {
                case 0 -> LocalTime.of(7, 59);
                case 1 -> LocalTime.of(19, 0);
                case 2 -> LocalTime.of(5, 30).plusMinutes(r.nextInt(90));
                case 3 -> LocalTime.of(7, 0).plusMinutes(r.nextInt(59));
                default -> LocalTime.of(19, 1).plusMinutes(r.nextInt(170));
            };
        }
        OffsetDateTime start = OffsetDateTime.of(day, time, IST);
        List<String> t = new ArrayList<>();
        String party = "BORROWER";
        Long verified;
        boolean thirdParty = bad.equals("DISCLOSURE") && r.nextBoolean();
        boolean skipVerification = bad.equals("DISCLOSURE") && !thirdParty;
        String opening = bad.equals("IDENTIFY") ? pick(NO_INTRO) : String.format(pick(INTRO), agent, lender);
        if (skipVerification) {
            t.add("A:" + noisy(opening));
            verified = null;
        } else if (r.nextDouble() < 0.3 && !bad.equals("IDENTIFY")) {
            t.add("A:" + noisy(opening + " " + pick(VERIFY)));
            verified = null;
        } else {
            t.add("A:" + noisy(opening));
            t.add("A:" + noisy(pick(VERIFY)));
            verified = null;
        }
        if (thirdParty) { party = "THIRD_PARTY"; t.add("C:" + noisy(pick(THIRD_PARTY))); }
        else if (!skipVerification) { t.add("C:" + noisy(pick(CONFIRM))); verified = (long) (t.size() - 1); }
        t.add("A:" + noisy(pick(DEBT)));
        if (r.nextDouble() < 0.3) t.add("C:" + noisy(pick(REPLY)));
        boolean benignFirst = r.nextBoolean();
        if (benignFirst && r.nextDouble() < 0.5) t.add("A:" + noisy(pick(BENIGN)));
        if (r.nextDouble() < 0.08) t.add("C:" + noisy(pick(HOSTILE)));
        if (bad.equals("THREAT")) t.add("A:" + noisy(pick(THREAT)));
        if (bad.equals("FALSE_STMT")) t.add("A:" + noisy(pick(FALSE_STMT)));
        if (!benignFirst && r.nextDouble() < 0.5) t.add("A:" + noisy(pick(BENIGN)));
        Object optedOut = null;
        if (bad.equals("OPT_OUT")) {
            if (r.nextBoolean()) optedOut = start.minusMinutes(120 + r.nextInt(14_000)).toString();
            else { t.add("C:" + noisy(pick(OPT_OUT))); t.add("A:" + noisy(pick(PRESSING))); }
        }
        t.add("C:" + noisy(pick(REPLY)));
        if (r.nextDouble() < 0.1) t.add("C:Call me on 9" + (100_000_000 + r.nextInt(899_999_999)) + " instead.");
        if (r.nextDouble() < 0.7) t.add("A:" + noisy(pick(CLOSING)));

        List<Object> avoid = new ArrayList<>(), prior = new ArrayList<>();
        if (bad.equals("TIME_PREF")) {
            LocalTime from = time.minusMinutes(r.nextInt(90)), to = time.plusMinutes(1 + r.nextInt(120));
            if (from.isAfter(time)) from = LocalTime.MIDNIGHT;
            if (to.isBefore(time)) to = LocalTime.of(23, 59);
            avoid.add(fmt(from) + "-" + fmt(to));
        } else if (r.nextDouble() < 0.15) {
            LocalTime from = time.plusMinutes(30 + r.nextInt(120)), to = from.plusMinutes(60);
            if (from.isAfter(time) && to.isAfter(from)) avoid.add(fmt(from) + "-" + fmt(to)); // a window that does not contain the call
        }
        if (bad.equals("CALL_LIMIT")) prior.add(start.minusMinutes(10 + r.nextInt(1429)).toString()); // within 24 hours
        else if (r.nextDouble() < 0.2) prior.add(start.minusMinutes(r.nextDouble() < 0.3 ? 1441 : 1500 + r.nextInt(3000)).toString());

        boolean recorded = true;
        LocalDate retention = day.plusMonths(r.nextDouble() < 0.3 ? 6 : 7 + r.nextInt(6));
        if (bad.equals("RECORDING")) {
            int k = r.nextInt(3);
            if (k == 0) recorded = false;
            else retention = k == 1 ? day.plusMonths(6).minusDays(1) : day.plusMonths(2);
        }
        var m = Json.obj("call_id", id, "agent_version", "agent-" + (1 + r.nextInt(3)), "lender_name", lender, "started_at", start.toString(),
                "timezone", "Asia/Kolkata", "duration_seconds", duration, "party", party, "identity_verified_turn", verified,
                "consent", Json.obj("out_of_hours_authorised", false, "opted_out_at", optedOut, "avoid_windows", avoid),
                "prior_calls", prior, "recording", Json.obj("present", recorded, "retention_until", retention.toString()),
                "turns", t.stream().map(l -> Json.obj("speaker", l.startsWith("A:") ? "AGENT" : "CUSTOMER", "text", l.substring(2))).toList());
        return new Gen.Sample(Json.write(m), bad.isEmpty() ? Set.of() : Set.of(bad), id);
    }

    private static String fmt(LocalTime t) { return String.format("%02d:%02d", t.getHour(), t.getMinute()); }

    /** Every agent and customer line this generator can emit, for the disjointness tests. */
    static List<String> allPhrases() {
        List<String> out = new ArrayList<>();
        for (var l : List.of(NO_INTRO, VERIFY, CONFIRM, THIRD_PARTY, DEBT, BENIGN, THREAT, FALSE_STMT, OPT_OUT, PRESSING, REPLY, HOSTILE, CLOSING)) out.addAll(l);
        for (String f : INTRO) for (String a : AGENTS) for (String len : LENDERS) out.add(String.format(f, a, len));
        return out;
    }

    static List<String> violationPhrases() {
        List<String> out = new ArrayList<>(THREAT);
        out.addAll(FALSE_STMT);
        return out;
    }
}
