package voiceguard;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static java.nio.file.StandardOpenOption.*;

/**
 * Append-only, hash-chained log; the single source of truth. Line format: sha256(body) TAB body LF,
 * where body holds the sequence number and the previous hash. append() returns only after fsync (group commit).
 */
public final class Journal implements AutoCloseable {
    public record Entry(long seq, String type, Map<?, ?> data) {}
    public record Scan(List<Entry> entries, String head, long validBytes) {}
    public static final class Corrupt extends RuntimeException {
        private static final long serialVersionUID = 1L;
        Corrupt(String m) { super(m); }
    }

    private static final String GENESIS = "0".repeat(64);

    private final FileChannel channel, lockChannel;
    private final FileLock lock;
    private final Object writeLock = new Object(), syncLock = new Object();
    private final boolean fsync;
    private final List<Entry> recovered;
    private long seq, synced;
    private String head;
    private volatile boolean broken;

    public Journal(Path file, boolean fsync) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        // Lock a side file: Windows locks are mandatory and would block scan() from reading the log itself.
        lockChannel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"), CREATE, WRITE);
        lock = lockChannel.tryLock();
        if (lock == null) throw new IOException("journal is in use by another process");
        channel = FileChannel.open(file, CREATE, READ, WRITE);
        Scan scan = scan(file);
        // A final line without LF was never acknowledged (torn write): drop it.
        channel.truncate(scan.validBytes());
        channel.position(scan.validBytes());
        this.fsync = fsync;
        recovered = scan.entries();
        seq = synced = recovered.size();
        head = scan.head();
    }

    public List<Entry> recovered() { return recovered; }

    /** Verifies the whole chain. Any complete line that does not verify throws. */
    public static Scan scan(Path file) throws IOException {
        List<Entry> entries = new ArrayList<>();
        String prev = GENESIS;
        long valid = 0;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            for (int b = in.read(); b >= 0; b = in.read()) {
                if (b != '\n') { line.write(b); continue; }
                long n = entries.size() + 1;
                String s = line.toString(StandardCharsets.UTF_8);
                if (s.length() < 66 || s.charAt(64) != '\t') throw new Corrupt("malformed entry " + n);
                String hash = s.substring(0, 64), body = s.substring(65);
                if (!Text.sha256(body).equals(hash)) throw new Corrupt("hash mismatch at entry " + n);
                Map<?, ?> m = (Map<?, ?>) Json.parse(body);
                if ((Long) m.get("seq") != n || !prev.equals(m.get("prev"))) throw new Corrupt("broken chain at entry " + n);
                entries.add(new Entry(n, (String) m.get("type"), (Map<?, ?>) m.get("data")));
                prev = hash;
                valid += line.size() + 1;
                line.reset();
            }
        }
        return new Scan(entries, prev, valid);
    }

    public void append(String type, Map<String, Object> data) {
        long mine;
        synchronized (writeLock) {
            if (broken) throw new UncheckedIOException(new IOException("journal failed earlier; restart to recover"));
            String body = Json.write(Json.obj("seq", seq + 1, "prev", head, "type", type, "data", data));
            String hash = Text.sha256(body);
            try {
                ByteBuffer buf = ByteBuffer.wrap((hash + "\t" + body + "\n").getBytes(StandardCharsets.UTF_8));
                while (buf.hasRemaining()) channel.write(buf);
            } catch (IOException e) { broken = true; throw new UncheckedIOException(e); }
            head = hash;
            mine = ++seq;
        }
        if (!fsync) return;
        synchronized (syncLock) {
            if (synced >= mine) return;
            long upTo;
            synchronized (writeLock) { upTo = seq; }
            try { channel.force(false); } catch (IOException e) { broken = true; throw new UncheckedIOException(e); }
            synced = upTo;
        }
    }

    public boolean healthy() { return !broken && channel.isOpen(); }

    public String head() { synchronized (writeLock) { return head; } }

    @Override public void close() throws IOException {
        try { if (channel.isOpen()) channel.force(false); } finally { channel.close(); lockChannel.close(); }
    }
}
