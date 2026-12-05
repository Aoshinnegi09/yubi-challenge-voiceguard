package voiceguard;

import java.util.*;

/** Quarantines an agent version when violations in its last `window` verdicts reach `threshold`. */
public final class Breaker {
    private final int window, minSamples;
    private final double threshold;
    private final Map<String, Deque<Boolean>> recent = new HashMap<>();
    private final Set<String> quarantined = new TreeSet<>();

    public Breaker(int window, int minSamples, double threshold) {
        this.window = window;
        this.minSamples = minSamples;
        this.threshold = threshold;
    }

    public synchronized void record(String agent, boolean violation) {
        Deque<Boolean> q = recent.computeIfAbsent(agent, a -> new ArrayDeque<>());
        q.addLast(violation);
        if (q.size() > window) q.removeFirst();
        if (q.size() >= minSamples && q.stream().filter(b -> b).count() >= threshold * q.size()) quarantined.add(agent);
    }

    public synchronized boolean isQuarantined(String agent) { return quarantined.contains(agent); }
    public synchronized List<String> quarantined() { return List.copyOf(quarantined); }
    public synchronized void release(String agent) { quarantined.remove(agent); recent.remove(agent); }
}
