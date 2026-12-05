package voiceguard;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Learned agent-language layer, used next to the regex rules for THREAT and FALSE_STMT.
 *
 * <p>One binary logistic-regression model per label over hashed features of the normalised sentence: words, word pairs,
 * words inside a negation scope, and character 3- to 5-grams of each word (so dropped letters, spelling variants and
 * Hinglish inflections still share features). Trained with AdaGrad from {@code model/agent-lines.tsv} at first use; the
 * training order is seeded, so the same corpus always gives the same weights.
 *
 * <p>Safety properties: the corpus digest must equal the policy's {@code model_corpus_digest}, so a corpus edit without
 * a policy version bump is refused; and RuleEngine only ever adds findings from this model, never removes one.
 */
public final class LexicalClassifier {
    public static final Path CORPUS = Path.of("model/agent-lines.tsv");
    static final List<String> LABELS = List.of("THREAT", "FALSE_STMT");
    private static final int BITS = 18, DIM = 1 << BITS, EPOCHS = 30;
    private static final long TRAIN_SEED = 20261204L;
    private static final double RATE = 0.4, L2 = 1e-5;
    private static final Set<String> NEGATORS = Set.of("not", "never", "no", "nobody", "nothing", "none", "dont", "wont", "cannot",
            "cant", "nahi", "nahin", "mat", "na", "neither");
    private static final Map<String, LexicalClassifier> CACHE = new ConcurrentHashMap<>();

    /** source is the corpus line number; expansions of one {a|b} line share it, so cross-validation never splits them. */
    public record Example(String label, String text, int source) {}

    static final int MAX_EXPANSIONS = 24;

    private final String digest;
    private final Map<String, float[]> weights;

    private LexicalClassifier(String digest, Map<String, float[]> weights) {
        this.digest = digest;
        this.weights = weights;
    }

    public String digest() { return digest; }

    /** The model for this corpus digest, trained once per process. Throws if the corpus on disk has a different digest. */
    public static LexicalClassifier forDigest(String expectedSha256) {
        return CACHE.computeIfAbsent(expectedSha256, sha -> {
            String text = readCorpusText(CORPUS);
            String actual = Text.sha256(text.replace("\r", ""));
            if (!actual.equals(sha))
                throw new IllegalStateException("model corpus " + CORPUS + " has digest " + actual + " but the policy pins " + sha
                        + ": bump the policy version and pin the new digest");
            return train(parse(text), TRAIN_SEED);
        });
    }

    static String readCorpusText(Path p) {
        try { return Files.readString(p); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static List<Example> parse(String text) {
        List<Example> out = new ArrayList<>();
        int n = 0;
        for (String line : text.replace("\r", "").split("\n")) {
            n++;
            if (line.isBlank() || line.startsWith("#")) continue;
            int tab = line.indexOf('\t');
            if (tab < 0) throw new IllegalArgumentException("corpus line " + n + " has no tab");
            String label = line.substring(0, tab), body = line.substring(tab + 1).strip();
            if (!label.equals("NONE") && !LABELS.contains(label)) throw new IllegalArgumentException("corpus line " + n + " has unknown label " + label);
            for (String variant : expand(body)) out.add(new Example(label, variant, n));
        }
        return out;
    }

    /** Expands {a|b|c} groups to their combinations; above MAX_EXPANSIONS a seeded draw (seed = the line itself) picks which. */
    static List<String> expand(String line) {
        List<List<String>> parts = new ArrayList<>();
        int i = 0;
        while (i < line.length()) {
            int open = line.indexOf('{', i);
            if (open < 0) { parts.add(List.of(line.substring(i))); break; }
            int close = line.indexOf('}', open);
            if (close < 0) throw new IllegalArgumentException("unclosed { in corpus line: " + line);
            parts.add(List.of(line.substring(i, open)));
            parts.add(List.of(line.substring(open + 1, close).split("\\|", -1)));
            i = close + 1;
        }
        long total = 1;
        for (var p : parts) total = Math.multiplyExact(total, p.size());
        List<Long> picks = new ArrayList<>();
        if (total <= MAX_EXPANSIONS) for (long k = 0; k < total; k++) picks.add(k);
        else {
            Random r = new Random(line.hashCode());
            Set<Long> seen = new LinkedHashSet<>();
            while (seen.size() < MAX_EXPANSIONS) seen.add(Math.floorMod(r.nextLong(), total));
            picks.addAll(seen);
        }
        List<String> out = new ArrayList<>();
        for (long k : picks) {
            StringBuilder b = new StringBuilder();
            long rest = k;
            for (var p : parts) { b.append(p.get((int) (rest % p.size()))); rest /= p.size(); }
            out.add(b.toString().replaceAll(" +", " ").strip());
        }
        return out;
    }

    static LexicalClassifier train(List<Example> data, long seed) {
        List<int[]> x = data.stream().map(e -> features(Text.normalise(e.text()))).toList();
        Map<String, float[]> w = new LinkedHashMap<>();
        for (String label : LABELS) {
            boolean[] y = new boolean[data.size()];
            for (int i = 0; i < y.length; i++) y[i] = data.get(i).label().equals(label);
            w.put(label, fit(x, y, seed));
        }
        return new LexicalClassifier(Text.sha256(String.valueOf(data)), Map.copyOf(w));
    }

    /** L2-regularised logistic regression, AdaGrad, class-balanced. The last weight is the bias. */
    private static float[] fit(List<int[]> x, boolean[] y, long seed) {
        float[] w = new float[DIM + 1];
        double[] g2 = new double[DIM + 1];
        long pos = 0;
        for (boolean b : y) if (b) pos++;
        double posWeight = pos == 0 ? 1 : (y.length - pos) / (double) pos;
        Integer[] order = new Integer[x.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Random r = new Random(seed);
        for (int epoch = 0; epoch < EPOCHS; epoch++) {
            Collections.shuffle(Arrays.asList(order), r);
            for (int i : order) {
                int[] f = x.get(i);
                double v = f.length == 0 ? 0 : 1 / Math.sqrt(f.length);
                double z = w[DIM];
                for (int j : f) z += w[j] * v;
                double g = (sigmoid(z) - (y[i] ? 1 : 0)) * (y[i] ? posWeight : 1);
                for (int j : f) {
                    double grad = g * v + L2 * w[j];
                    g2[j] += grad * grad;
                    w[j] -= (float) (RATE * grad / Math.sqrt(g2[j] + 1e-8));
                }
                g2[DIM] += g * g;
                w[DIM] -= (float) (RATE * g / Math.sqrt(g2[DIM] + 1e-8));
            }
        }
        return w;
    }

    private static double sigmoid(double z) { return 1 / (1 + Math.exp(-z)); }

    /** Probability-like score in [0,1] that the text is an instance of the label: the maximum over its sentences and the whole turn. */
    public double score(String label, String rawText) {
        float[] w = weights.get(label);
        if (w == null) throw new IllegalArgumentException("no model for " + label);
        double best = scoreNormalised(w, Text.normalise(rawText));
        String[] sentences = rawText.split("[.!?;]+");
        if (sentences.length > 1) for (String s : sentences) best = Math.max(best, scoreNormalised(w, Text.normalise(s)));
        return best;
    }

    private static double scoreNormalised(float[] w, String norm) {
        if (norm.isEmpty()) return 0;
        int[] f = features(norm);
        double v = f.length == 0 ? 0 : 1 / Math.sqrt(f.length);
        double z = w[DIM];
        for (int j : f) z += w[j] * v;
        return sigmoid(z);
    }

    /** Distinct hashed feature indices of an already normalised sentence. */
    static int[] features(String norm) {
        String[] tok = norm.isEmpty() ? new String[0] : norm.split(" ");
        Set<Integer> out = new TreeSet<>();
        int negLeft = 0;
        for (int i = 0; i < tok.length; i++) {
            String t = tok[i];
            out.add(hash("w:" + t));
            if (negLeft > 0) { out.add(hash("n:" + t)); negLeft--; }
            if (NEGATORS.contains(t)) negLeft = 3;
            if (i + 1 < tok.length) out.add(hash("b:" + t + " " + tok[i + 1]));
            String padded = "^" + t + "$";
            for (int n = 3; n <= 5; n++)
                for (int k = 0; k + n <= padded.length(); k++) out.add(hash("c:" + padded.substring(k, k + n)));
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Murmur3 finaliser over String.hashCode, folded to the table size. */
    private static int hash(String s) {
        int h = s.hashCode();
        h ^= h >>> 16; h *= 0x85ebca6b; h ^= h >>> 13; h *= 0xc2b2ae35; h ^= h >>> 16;
        return h & (DIM - 1);
    }

    /**
     * Out-of-fold scores from k-fold cross-validation over the corpus, for threshold calibration (`make calibrate`).
     * Folds are assigned after a seeded shuffle, so the result is reproducible.
     */
    static Map<String, double[]> outOfFold(List<Example> data, int k, long seed) {
        List<Integer> sources = data.stream().map(Example::source).distinct().collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        Collections.shuffle(sources, new Random(seed));
        Map<Integer, Integer> foldOf = new HashMap<>();
        for (int i = 0; i < sources.size(); i++) foldOf.put(sources.get(i), i % k);
        int[] fold = new int[data.size()];
        for (int i = 0; i < data.size(); i++) fold[i] = foldOf.get(data.get(i).source());
        Map<String, double[]> oof = new LinkedHashMap<>();
        for (String label : LABELS) oof.put(label, new double[data.size()]);
        for (int f = 0; f < k; f++) {
            List<Example> train = new ArrayList<>();
            for (int i = 0; i < data.size(); i++) if (fold[i] != f) train.add(data.get(i));
            LexicalClassifier m = train(train, seed);
            for (int i = 0; i < data.size(); i++)
                if (fold[i] == f) for (String label : LABELS) oof.get(label)[i] = m.score(label, data.get(i).text());
        }
        return oof;
    }
}
