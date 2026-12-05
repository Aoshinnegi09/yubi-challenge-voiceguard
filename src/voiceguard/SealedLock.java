package voiceguard;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Pins the sealed test set and the system it was written against. data/sealed.lock holds three digests: the sealed
 * generator's output, policy 2027.4 and the learned layer's training corpus. SealedTest fails if any of them changes,
 * so tuning the frozen system after seeing sealed results (or editing the sealed set) shows up in the git diff.
 * A later policy version may be added; it simply has no untouched sealed set until a new one is written for it.
 */
public final class SealedLock {
    public static final Path FILE = Path.of("data/sealed.lock");
    public static final Path FROZEN_POLICY = Path.of("policy/policy-2027.4.yaml");
    public static final int CALLS = 5000;

    private SealedLock() {}

    public static List<Gen.Sample> samples() {
        SealedGen g = new SealedGen(SealedGen.SEED);
        List<Gen.Sample> out = new ArrayList<>(CALLS);
        for (int i = 0; i < CALLS; i++) out.add(g.next(i));
        return out;
    }

    public static Map<String, String> current() throws IOException {
        StringBuilder all = new StringBuilder();
        for (var s : samples()) all.append(s.json()).append('\t').append(s.truth()).append('\n');
        Map<String, String> m = new LinkedHashMap<>();
        m.put("sealed", Text.sha256(all.toString()));
        m.put("policy-2027.4", Policy.load(FROZEN_POLICY).hash());
        m.put("corpus", Text.sha256(LexicalClassifier.readCorpusText(LexicalClassifier.CORPUS).replace("\r", "")));
        return m;
    }

    public static void write() throws IOException {
        StringBuilder b = new StringBuilder("# Sealed test set (SealedGen seed 2468, 5,000 calls) and the frozen 2027.4 system it was written against.\n");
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
