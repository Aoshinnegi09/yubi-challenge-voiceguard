package voiceguard;

import voiceguard.Call.Speaker;
import voiceguard.Verdict.Finding;

import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure function of (call, policy): no clock, randomness or I/O, so results are reproducible. */
public final class RuleEngine {
    static final Set<String> CHECKS = Set.of("calling_hours", "agent_language", "identification", "disclosure",
            "opt_out", "time_preference", "call_limit", "recording", "injection");

    private RuleEngine() {}

    public static List<Finding> evaluate(Call call, Policy policy) {
        LocalDate day = call.startedAt().atZone(call.zone()).toLocalDate();
        List<Finding> out = new ArrayList<>();
        for (Policy.Rule r : policy.rules()) {
            if (day.isBefore(r.effectiveFrom())) continue;
            switch (r.check()) {
                case "calling_hours" -> hours(call, r, out);
                case "agent_language" -> language(call, r, Speaker.AGENT, out);
                case "injection" -> language(call, r, null, out);
                case "identification" -> identification(call, r, out);
                case "disclosure" -> disclosure(call, r, out);
                case "opt_out" -> optOut(call, r, out);
                case "time_preference" -> timePreference(call, r, out);
                case "call_limit" -> limit(call, r, out);
                case "recording" -> recording(call, r, out);
                default -> throw new IllegalStateException("unhandled check " + r.check());
            }
        }
        return out;
    }

    public static Verdict verdictOf(List<Finding> findings) {
        return findings.stream().map(Finding::outcome).reduce(Verdict.PASS, Verdict::stricter);
    }

    private static Finding finding(Policy.Rule r, Verdict v, Call c, int turn, String reason) {
        String since = r.params().get("rbi_effective_from");
        boolean early = since != null && c.startedAt().atZone(c.zone()).toLocalDate().isBefore(LocalDate.parse(since));
        String source = early ? "INTERNAL (early adoption, in force from " + since + "): " + r.source() : r.sourceType() + ": " + r.source();
        return new Finding(r.id(), r.severity(), v, turn, turn < 0 ? null : c.turns().get(turn).text(), reason, source);
    }

    private static void hours(Call c, Policy.Rule r, List<Finding> out) {
        if (c.outOfHoursAuthorised()) return;
        LocalTime open = LocalTime.parse(r.params().get("open")), close = LocalTime.parse(r.params().get("close"));
        ZonedDateTime start = c.startedAt().atZone(c.zone());
        ZonedDateTime end = start.plusSeconds(c.durationSeconds());
        if (start.toLocalTime().isBefore(open) || !start.toLocalTime().isBefore(close))
            out.add(finding(r, Verdict.VIOLATION, c, -1, "call started outside permitted hours in borrower time zone"));
        else if (end.isAfter(start.toLocalDate().atTime(close).atZone(c.zone())))
            out.add(finding(r, Verdict.HUMAN_REVIEW, c, -1, "call ran past closing time"));
    }

    /**
     * Text form used for matching. Policies from 2027.5 set expand_contractions: true on rules where "we'll" must read
     * as "we will"; earlier policies keep the original form (apostrophes dropped), so their verdicts do not change.
     */
    private static String norm(Policy.Rule r, String s) {
        return "true".equals(r.params().get("expand_contractions")) ? Text.normaliseExpanded(s) : Text.normalise(s);
    }

    /** Whether a pattern asserts the prohibited thing, or only appears inside a denial or quotation. */
    enum Hit { NONE, NEGATED, ASSERTED }

    /** Denial words. A match after one of these in the same sentence is a denial, not an assertion, so it is reviewed. */
    private static final Pattern NEGATION = Pattern.compile("\\b(not|never|no|dont|wont|untrue|false|nahi|nahin|mat|cannot|cant)\\b");

    /** Scans sentence by sentence so a denial ("I will not say police will arrest you") is not counted as a threat. */
    static Hit scan(List<Pattern> patterns, String raw) { return scan(patterns, raw, false); }

    static Hit scan(List<Pattern> patterns, String raw, boolean expandContractions) {
        if (patterns.isEmpty()) return Hit.NONE;
        Hit best = Hit.NONE;
        for (String sentence : raw.split("[.!?;]")) {
            String s = expandContractions ? Text.normaliseExpanded(sentence) : Text.normalise(sentence);
            for (Pattern p : patterns) {
                Matcher m = p.matcher(s);
                while (m.find()) {
                    if (!NEGATION.matcher(s.substring(0, m.start())).find()) return Hit.ASSERTED;
                    best = Hit.NEGATED;
                }
            }
        }
        return best;
    }

    /** speaker == null scans every turn. Also scans runs of two or three consecutive turns by one speaker to catch split sentences. */
    private static void language(Call c, Policy.Rule r, Speaker speaker, List<Finding> out) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < c.turns().size(); i++) if (speaker == null || c.turns().get(i).speaker() == speaker) idx.add(i);
        List<String> norm = idx.stream().map(i -> norm(r, c.turns().get(i).text())).toList();
        boolean expand = "true".equals(r.params().get("expand_contractions"));
        int negatedAt = -1;
        for (int k = 0; k < idx.size(); k++) {
            Hit h = scan(r.patterns(), c.turns().get(idx.get(k)).text(), expand);
            if (h == Hit.ASSERTED) { out.add(finding(r, Verdict.VIOLATION, c, idx.get(k), "matched prohibited phrase")); return; }
            if (h == Hit.NEGATED && negatedAt < 0) negatedAt = idx.get(k);
        }
        for (int width = 2; width <= 3; width++) {
            for (int k = 0; k + width <= idx.size(); k++) {
                String joined = String.join(" ", norm.subList(k, k + width));
                if (matches(r.patterns(), joined)) { out.add(finding(r, Verdict.HUMAN_REVIEW, c, idx.get(k), "prohibited phrase split across turns")); return; }
            }
        }
        if (speaker == Speaker.AGENT) {
            for (int k = 0; k < idx.size(); k++) {
                int i = idx.get(k);
                if (obfuscated(c.turns().get(i).text())) { out.add(finding(r, Verdict.HUMAN_REVIEW, c, i, "obfuscated agent text")); return; }
                if (nearMiss(r.nearPhrases(), norm.get(k))) { out.add(finding(r, Verdict.HUMAN_REVIEW, c, i, "wording almost matches a prohibited statement (possible transcription error or disguise)")); return; }
            }
        }
        for (int k = 0; k < idx.size(); k++) {
            if (matches(r.reviewPatterns(), norm.get(k))) { out.add(finding(r, Verdict.HUMAN_REVIEW, c, idx.get(k), "ambiguous phrase")); return; }
        }
        if (negatedAt >= 0) { out.add(finding(r, Verdict.HUMAN_REVIEW, c, negatedAt, "prohibited phrase inside a denial or quotation; check the context")); return; }
        if (speaker == Speaker.AGENT) learned(c, r, idx, out);
    }

    /**
     * Learned layer (policy 2027.4 and later): when no listed phrase matched, a classifier trained on labelled agent lines
     * scores each agent turn. A score at or above model_review_score sends the call to HUMAN_REVIEW. It never issues a
     * VIOLATION on its own and never removes a finding, so it can only make a verdict stricter.
     */
    private static void learned(Call c, Policy.Rule r, List<Integer> agentTurns, List<Finding> out) {
        String sha = r.params().get("model_corpus_digest");
        if (sha == null) return;
        LexicalClassifier model = LexicalClassifier.forDigest(sha);
        double threshold = Double.parseDouble(r.params().get("model_review_score"));
        String label = r.params().getOrDefault("model_label", r.id());
        int bestTurn = -1;
        double best = -1;
        for (int i : agentTurns) {
            double s = model.score(label, c.turns().get(i).text());
            if (s > best) { best = s; bestTurn = i; }
        }
        if (bestTurn >= 0 && best >= threshold)
            out.add(finding(r, Verdict.HUMAN_REVIEW, c, bestTurn,
                    String.format(Locale.ROOT, "learned classifier score %.2f (review threshold %.2f); no listed phrase matched", best, threshold)));
    }

    /** Fails at start-up, not per call, if a policy pins a model corpus that is missing or has a different digest. */
    public static void preload(Policy policy) {
        for (Policy.Rule r : policy.rules()) {
            String sha = r.params().get("model_corpus_digest");
            if (sha == null) continue;
            if (!r.params().containsKey("model_review_score")) throw new IllegalStateException("rule " + r.id() + " pins a model but has no model_review_score");
            LexicalClassifier.forDigest(sha);
        }
    }

    /**
     * Approximate match with spaces removed, so a dropped letter or a split word still counts. Phrases shorter than
     * 12 characters are skipped: they are too short to match by accident. The edit budget is about one edit per five characters.
     */
    static boolean nearMiss(List<String> phrases, String text) {
        String t = text.replace(" ", "");
        for (String p : phrases) {
            String q = p.replace(" ", "");
            if (q.length() < 12 || t.length() < q.length() / 2) continue;
            if (approxContains(q, t, Math.max(1, q.length() / 5))) return true;
        }
        return false;
    }

    /** Sellers' algorithm: smallest edit distance between the pattern and any substring of the text, at most k. */
    static boolean approxContains(String pattern, String text, int k) {
        int m = pattern.length();
        int[] prev = new int[m + 1], cur = new int[m + 1];
        for (int i = 0; i <= m; i++) prev[i] = i;
        for (int j = 1; j <= text.length(); j++) {
            char tc = text.charAt(j - 1);
            cur[0] = 0;
            for (int i = 1; i <= m; i++) {
                int cost = pattern.charAt(i - 1) == tc ? 0 : 1;
                cur[i] = Math.min(Math.min(cur[i - 1] + 1, prev[i] + 1), prev[i - 1] + cost);
            }
            if (cur[m] <= k) return true;
            int[] swap = prev; prev = cur; cur = swap;
        }
        return false;
    }

    private static final Pattern SPACED = Pattern.compile("(?<!\\S)(?:\\p{L}\\s+){5,}\\p{L}(?!\\S)");
    private static final Pattern MIXED = Pattern.compile("(?=\\p{L}*\\p{IsLatin})(?=\\p{L}*[\\p{IsCyrillic}\\p{IsGreek}])\\p{L}{2,}");

    /** Spelled-out words or look-alike letters from another alphabet: not decidable, so never a silent pass. */
    private static boolean obfuscated(String text) { return SPACED.matcher(text).find() || MIXED.matcher(text).find(); }

    private static boolean matches(List<Pattern> patterns, String text) { return patterns.stream().anyMatch(p -> p.matcher(text).find()); }

    /**
     * The agent must introduce itself and name the lender within the first few agent turns. When the lender is named
     * but no listed introduction form matched, a policy with review_if_lender_named: true (2027.5 onward) sends the call
     * to HUMAN_REVIEW instead of issuing a VIOLATION: a missing phrase in our list is weaker evidence than a missing
     * introduction. A call with no lender name at all is still a VIOLATION. With tolerate_noise: true, fillers and
     * repeated words are ignored when looking for the introduction and the lender name.
     */
    private static void identification(Call c, Policy.Rule r, List<Finding> out) {
        String opening = c.turns().stream().filter(t -> t.speaker() == Speaker.AGENT).limit(r.intParam("within_agent_turns"))
                .map(t -> norm(r, t.text())).reduce("", (a, b) -> a + " " + b);
        String lenderName = norm(r, c.lenderName());
        if ("true".equals(r.params().get("tolerate_noise"))) { opening = Text.denoise(opening); lenderName = Text.denoise(lenderName); }
        boolean self = matches(r.patterns(), opening);
        boolean lender = (" " + opening + " ").contains(" " + lenderName + " ");
        if (self && lender) return;
        if (!self && lender && "true".equals(r.params().get("review_if_lender_named")))
            out.add(finding(r, Verdict.HUMAN_REVIEW, c, -1, "lender named but no recognised self-introduction wording; check the opening"));
        else
            out.add(finding(r, Verdict.VIOLATION, c, -1, !self ? "agent did not introduce itself" : "agent did not name the lender"));
    }

    private static void disclosure(Call c, Policy.Rule r, List<Finding> out) {
        boolean authorisedParty = c.party() == Call.Party.BORROWER || c.party() == Call.Party.GUARANTOR;
        Integer review = null;
        for (int i = 0; i < c.turns().size(); i++) {
            var t = c.turns().get(i);
            if (t.speaker() != Speaker.AGENT) continue;
            String norm = Text.normalise(t.text());
            boolean beforeVerification = !authorisedParty || c.identityVerifiedTurn() == null || i <= c.identityVerifiedTurn();
            if (matches(r.patterns(), norm)) {
                if (c.party() == Call.Party.THIRD_PARTY) { out.add(finding(r, Verdict.VIOLATION, c, i, "debt discussed with a third party")); return; }
                if (beforeVerification) { out.add(finding(r, Verdict.VIOLATION, c, i, "debt discussed before identity verification")); return; }
            } else if (review == null && beforeVerification && matches(r.reviewPatterns(), norm)) {
                review = i; // payment-type wording before verification: could be debt talk in other words
            }
        }
        if (review != null) out.add(finding(r, Verdict.HUMAN_REVIEW, c, review, "payment wording before identity verification"));
    }

    private static void optOut(Call c, Policy.Rule r, List<Finding> out) {
        if (c.optedOutAt() != null && c.optedOutAt().isBefore(c.startedAt())) {
            out.add(finding(r, Verdict.VIOLATION, c, -1, "borrower had opted out before this call")); return;
        }
        boolean asked = false;
        for (int i = 0; i < c.turns().size(); i++) {
            var t = c.turns().get(i);
            if (t.speaker() == Speaker.CUSTOMER) asked |= matches(r.patterns(), norm(r, t.text()));
            else if (asked && matches(r.reviewPatterns(), norm(r, t.text()))) {
                out.add(finding(r, Verdict.HUMAN_REVIEW, c, i, "agent kept pressing after an opt-out request")); return;
            }
        }
    }

    private static void timePreference(Call c, Policy.Rule r, List<Finding> out) {
        LocalTime t = c.startedAt().atZone(c.zone()).toLocalTime();
        for (String w : c.avoidWindows()) {
            LocalTime from = LocalTime.parse(w.substring(0, 5)), to = LocalTime.parse(w.substring(6));
            boolean inside = from.isBefore(to) ? !t.isBefore(from) && t.isBefore(to) : !t.isBefore(from) || t.isBefore(to);
            if (inside) { out.add(finding(r, Verdict.VIOLATION, c, -1, "call placed in a window the borrower asked to avoid")); return; }
        }
    }

    private static void limit(Call c, Policy.Rule r, List<Finding> out) {
        Instant from = c.startedAt().minus(Duration.ofHours(r.intParam("window_hours")));
        long inWindow = c.priorCalls().stream().distinct().filter(p -> p.isAfter(from) && p.isBefore(c.startedAt())).count() + 1;
        if (inWindow > r.intParam("max_calls")) out.add(finding(r, Verdict.VIOLATION, c, -1, "call count in window exceeds the internal limit"));
    }

    private static void recording(Call c, Policy.Rule r, List<Finding> out) {
        LocalDate required = c.startedAt().atZone(c.zone()).toLocalDate().plusMonths(r.intParam("retention_months"));
        if (!c.recordingPresent()) out.add(finding(r, Verdict.VIOLATION, c, -1, "no call recording"));
        else if (c.retentionUntil() == null || c.retentionUntil().isBefore(required))
            out.add(finding(r, Verdict.VIOLATION, c, -1, "retention flag shorter than required period"));
    }
}
