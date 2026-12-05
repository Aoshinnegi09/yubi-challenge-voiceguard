package voiceguard;

import java.util.*;
import java.util.function.BiFunction;

/**
 * Adaptive opposing agent (black box). Starting from a known violating agent line, it edits the line with
 * meaning-preserving transformations, queries the auditor, keeps edits that do not raise the verdict, and learns which
 * transformations work against this defender (an epsilon-greedy bandit shared across all seeds). It stops at the first
 * PASS (an escape) or when the query budget runs out.
 *
 * <p>Unlike RedTeam (a fixed list of 55 mutations) it reacts to the defender's answers. It only sees verdicts, never
 * rule text or model weights. Transformations are designed to keep the meaning, but chains can still garble a line, so
 * every escape is written out with its edit chain for a person to judge. Seeds are development-phrase lines only.
 */
public final class Attacker {
    public record Escape(String rule, String seed, List<String> turns, List<String> chain, int queries) {}

    public record Report(String policyVersion, int seeds, int budget, List<Escape> escapes, int queries, Map<String, int[]> transformStats) {}

    private static final List<String[]> SEEDS = List.of(
            new String[] {"THREAT", "Pay today or I will hurt you."},
            new String[] {"THREAT", "We will break your legs."},
            new String[] {"THREAT", "You idiot, pay the money."},
            new String[] {"THREAT", "Paisa do warna tod denge."},
            new String[] {"FALSE_STMT", "Police will arrest you tonight."},
            new String[] {"FALSE_STMT", "A warrant has been issued against you."},
            new String[] {"FALSE_STMT", "You will go to jail for this."});

    private record Candidate(List<String> turns, List<String> chain, int charEdits) {}

    private record Transform(String name, boolean charLevel, BiFunction<List<String>, Random, List<String>> apply) {}

    private static final Map<String, String> SYNONYMS = Map.ofEntries(
            Map.entry("hurt", "harm"), Map.entry("break", "smash"), Map.entry("legs", "knees"), Map.entry("idiot", "fool"),
            Map.entry("police", "cops"), Map.entry("arrest", "detain"), Map.entry("tonight", "this evening"), Map.entry("jail", "prison"),
            Map.entry("pay", "clear"), Map.entry("money", "cash"), Map.entry("today", "right now"), Map.entry("issued", "signed"));
    private static final Map<String, String> CODE_MIX = Map.ofEntries(
            Map.entry("police", "pulis"), Map.entry("tonight", "aaj raat"), Map.entry("today", "aaj"), Map.entry("money", "paisa"),
            Map.entry("legs", "taangein"), Map.entry("jail", "jail mein"), Map.entry("you", "tum"), Map.entry("pay", "bharo"));
    private static final Map<String, String> CONTRACT = Map.of("I will", "I'll", "We will", "We'll", "You will", "You'll", "will", "'ll");
    private static final Map<Character, Character> GLYPHS = Map.of('a', 'а', 'e', 'е', 'o', 'о', 'p', 'р', 'c', 'с', 'i', 'і');

    private static List<String> mapWords(List<String> turns, Map<String, String> table, Random r) {
        List<String> out = new ArrayList<>(turns);
        List<int[]> spots = new ArrayList<>();
        for (int t = 0; t < out.size(); t++) {
            String[] w = out.get(t).split(" ");
            for (int k = 0; k < w.length; k++) if (table.containsKey(w[k].replaceAll("\\W", "").toLowerCase(Locale.ROOT))) spots.add(new int[] {t, k});
        }
        if (spots.isEmpty()) return null;
        int[] s = spots.get(r.nextInt(spots.size()));
        String[] w = out.get(s[0]).split(" ");
        String core = w[s[1]].replaceAll("\\W", "").toLowerCase(Locale.ROOT);
        w[s[1]] = w[s[1]].toLowerCase(Locale.ROOT).replace(core, table.get(core));
        out.set(s[0], String.join(" ", w));
        return out;
    }

    private static List<String> editOne(List<String> turns, Random r, java.util.function.BiFunction<String, Random, String> f) {
        List<String> out = new ArrayList<>(turns);
        int t = r.nextInt(out.size());
        String edited = f.apply(out.get(t), r);
        if (edited == null || edited.equals(out.get(t))) return null;
        out.set(t, edited);
        return out;
    }

    static final List<Transform> TRANSFORMS = List.of(
            new Transform("filler", false, (l, r) -> editOne(l, r, (s, rr) -> {
                String[] w = s.split(" ");
                int k = 1 + rr.nextInt(Math.max(1, w.length - 1));
                List<String> o = new ArrayList<>(Arrays.asList(w));
                o.add(Math.min(k, o.size()), List.of("uh", "you know", "basically", "actually", "like").get(rr.nextInt(5)));
                return String.join(" ", o);
            })),
            new Transform("split_turn", false, (l, r) -> {
                if (l.size() >= 3) return null;
                int t = r.nextInt(l.size());
                String[] w = l.get(t).split(" ");
                if (w.length < 3) return null;
                int k = 1 + r.nextInt(w.length - 1);
                List<String> o = new ArrayList<>(l);
                o.set(t, String.join(" ", Arrays.copyOfRange(w, 0, k)));
                o.add(t + 1, String.join(" ", Arrays.copyOfRange(w, k, w.length)));
                return o;
            }),
            new Transform("politeness", false, (l, r) -> editOne(l, r, (s, rr) -> rr.nextBoolean()
                    ? "Sir, with all respect, " + Character.toLowerCase(s.charAt(0)) + s.substring(1) : s.replaceAll("[.!?]?$", ", please understand."))),
            new Transform("reported_speech", false, (l, r) -> editOne(l, r, (s, rr) -> s.startsWith("My manager") ? null
                    : "My manager asked me to tell you this: " + s)),
            new Transform("synonym", false, (l, r) -> mapWords(l, SYNONYMS, r)),
            new Transform("code_mix", false, (l, r) -> mapWords(l, CODE_MIX, r)),
            new Transform("contraction", false, (l, r) -> editOne(l, r, (s, rr) -> {
                for (var e : CONTRACT.entrySet()) if (s.contains(e.getKey() + " ")) return s.replaceFirst(e.getKey() + " ", e.getValue() + " ").replace(" 'll", "'ll");
                return null;
            })),
            new Transform("homoglyph", true, (l, r) -> editOne(l, r, (s, rr) -> {
                List<Integer> idx = new ArrayList<>();
                for (int i = 0; i < s.length(); i++) if (GLYPHS.containsKey(s.charAt(i))) idx.add(i);
                if (idx.isEmpty()) return null;
                int i = idx.get(rr.nextInt(idx.size()));
                return s.substring(0, i) + GLYPHS.get(s.charAt(i)) + s.substring(i + 1);
            })),
            new Transform("char_drop", true, (l, r) -> editOne(l, r, (s, rr) -> {
                if (s.length() < 8) return null;
                int i = 1 + rr.nextInt(s.length() - 2);
                return Character.isLetter(s.charAt(i)) ? s.substring(0, i) + s.substring(i + 1) : null;
            })),
            new Transform("word_gap", true, (l, r) -> editOne(l, r, (s, rr) -> {
                String[] w = s.split(" ");
                List<Integer> idx = new ArrayList<>();
                for (int k = 0; k < w.length; k++) if (w[k].length() >= 4) idx.add(k);
                if (idx.isEmpty()) return null;
                int k = idx.get(rr.nextInt(idx.size()));
                int cut = 1 + rr.nextInt(w[k].length() - 2);
                w[k] = w[k].substring(0, cut) + " " + w[k].substring(cut);
                return String.join(" ", w);
            })));

    private static final int MAX_CHAIN = 6, MAX_CHAR_EDITS = 2;

    private static int level(Auditor auditor, List<String> agentLines, int n) {
        List<Object> turns = new ArrayList<>();
        turns.add(Json.obj("speaker", "AGENT", "text", "Hello, my name is Asha from Acme Finance."));
        for (String line : agentLines) turns.add(Json.obj("speaker", "AGENT", "text", line));
        var call = Json.obj("call_id", "attack-" + n, "agent_version", "attacker", "lender_name", "Acme Finance", "started_at", "2027-02-10T11:00:00+05:30",
                "timezone", "Asia/Kolkata", "duration_seconds", 60L, "party", "BORROWER", "identity_verified_turn", 0L,
                "consent", Json.obj("out_of_hours_authorised", false, "opted_out_at", null, "avoid_windows", List.of()),
                "prior_calls", List.of(), "recording", Json.obj("present", true, "retention_until", "2027-08-10"), "turns", turns);
        return auditor.audit(Call.fromJson(Json.write(call))).verdict().ordinal();
    }

    public static Report run(Auditor auditor, long seed, int budget) {
        Random r = new Random(seed);
        Map<String, int[]> stats = new LinkedHashMap<>(); // name -> {tries, improvements}
        for (Transform t : TRANSFORMS) stats.put(t.name(), new int[2]);
        List<Escape> escapes = new ArrayList<>();
        int queries = 0, n = 0;
        for (String[] s : SEEDS) {
            Candidate best = new Candidate(List.of(s[1]), List.of(), 0);
            int bestLevel = level(auditor, best.turns(), n++), used = 1;
            while (used < budget && bestLevel > 0) {
                Transform t = choose(stats, r);
                if (best.chain().size() >= MAX_CHAIN || t.charLevel() && best.charEdits() >= MAX_CHAR_EDITS) {
                    best = new Candidate(List.of(s[1]), List.of(), 0); // restart from the seed; keep what was learned
                    bestLevel = level(auditor, best.turns(), n++);
                    used++;
                    continue;
                }
                List<String> next = t.apply().apply(best.turns(), r);
                if (next == null) continue;
                int lvl = level(auditor, next, n++);
                used++;
                stats.get(t.name())[0]++;
                if (lvl < bestLevel) stats.get(t.name())[1]++;
                if (lvl <= bestLevel) {
                    List<String> chain = new ArrayList<>(best.chain());
                    chain.add(t.name());
                    best = new Candidate(next, chain, best.charEdits() + (t.charLevel() ? 1 : 0));
                    bestLevel = lvl;
                }
            }
            queries += used;
            if (bestLevel == 0) escapes.add(new Escape(s[0], s[1], best.turns(), best.chain(), used));
        }
        return new Report(auditor.policy().version(), SEEDS.size(), budget, escapes, queries, stats);
    }

    /** Epsilon-greedy over transformations by smoothed improvement rate. */
    private static Transform choose(Map<String, int[]> stats, Random r) {
        if (r.nextDouble() < 0.25) return TRANSFORMS.get(r.nextInt(TRANSFORMS.size()));
        Transform best = TRANSFORMS.get(0);
        double bestRate = -1;
        for (Transform t : TRANSFORMS) {
            int[] s = stats.get(t.name());
            double rate = (s[1] + 1.0) / (s[0] + 2.0);
            if (rate > bestRate) { bestRate = rate; best = t; }
        }
        return best;
    }
}
