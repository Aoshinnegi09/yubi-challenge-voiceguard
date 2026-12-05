package voiceguard;

import java.io.IOException;
import java.nio.file.*;

/**
 * Makes edits to the held-out data visible. The lock file holds a SHA-256 of what the held-out generator produces.
 * Changing a held-out phrase changes the digest and fails a test until someone runs `make heldout-lock`, so the
 * change appears in the git diff instead of passing silently. This detects edits; it cannot prove nobody tuned
 * rules after reading the held-out scores, so the history and docs/results.md still matter.
 */
public final class HeldOutLock {
    public static final Path FILE = Path.of("data/heldout.lock");
    static final long SEED = 777;
    static final int CALLS = 500;

    private HeldOutLock() {}

    public static String digest() {
        Gen g = new Gen(SEED, true);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < CALLS; i++) all.append(g.next(i).json()).append('\n');
        return Text.sha256(all.toString());
    }

    public static void write() throws IOException {
        Files.writeString(FILE, digest() + "\n");
    }

    public static String stored() throws IOException {
        return Files.readString(FILE).trim();
    }
}
