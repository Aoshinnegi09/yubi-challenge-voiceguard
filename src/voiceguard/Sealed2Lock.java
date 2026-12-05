package voiceguard;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Pins the second sealed test set and the detector it was written against. data/sealed-2.lock holds SHA-256 digests of
 * the generator's output, policy 2027.5, the learned layer's training corpus and the source files that decide a rule
 * verdict. The digests of the detector files were recorded before the generator was written; Sealed2Test fails if any
 * of them changes later, so tuning the detector after reading sealed results (or editing the set) shows in the git diff.
 * Re-recording the lock is possible (`make sealed2-lock`) but then the set is no longer sealed for that detector.
 */
public final class Sealed2Lock {
    public static final Path FILE = Path.of("data/sealed-2.lock");
    public static final Path FROZEN_POLICY = Path.of("policy/policy-2027.5.yaml");
    public static final int CALLS = 5000;
    /** The files that decide a rule verdict. Line endings are normalised so a Windows checkout gives the same digest. */
    public static final List<String> DETECTOR_FILES = List.of("RuleEngine", "Text", "LexicalClassifier", "Policy", "Call");

    private Sealed2Lock() {}

    public static List<Gen.Sample> samples() {
        Sealed2Gen g = new Sealed2Gen(Sealed2Gen.SEED);
        List<Gen.Sample> out = new ArrayList<>(CALLS);
        for (int i = 0; i < CALLS; i++) out.add(g.next(i));
        return out;
    }

    public static Map<String, String> current() throws IOException {
        StringBuilder all = new StringBuilder();
        for (var s : samples()) all.append(s.json()).append('\t').append(s.truth()).append('\n');
        Map<String, String> m = new LinkedHashMap<>();
        m.put("sealed-2", Text.sha256(all.toString()));
        m.put("policy-2027.5", Policy.load(FROZEN_POLICY).hash());
        m.put("corpus", Text.sha256(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS).replace("\r", "")));
        for (String f : DETECTOR_FILES) m.put("src/" + f, Text.sha256(Files.readString(Path.of("src/voiceguard/" + f + ".java")).replace("\r", "")));
        return m;
    }

    public static void write() throws IOException {
        StringBuilder b = new StringBuilder("# Second sealed test set (Sealed2Gen seed 1357, 5,000 calls) and the frozen 2027.5 detector it was written against.\n")
                .append("# The detector digests below were recorded on 2026-12-05 at 06:51 UTC, before the generator was written.\n");
        current().forEach((k, v) -> b.append(k).append(' ').append(v).append('\n'));
        Files.writeString(FILE, b.toString());
    }

    public static Map<String, String> stored() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        for (String line : Files.readAllLines(FILE)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] kv = line.strip().split(" ");
            m.put(kv[0], kv[1]);
        }
        return m;
    }
}
