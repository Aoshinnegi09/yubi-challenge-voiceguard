package voiceguard;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Idempotent, durable, bounded audit pipeline.
 * Accept = reserve capacity, claim the call id, fsync ACCEPT, enqueue. Finish = fsync VERDICT, publish.
 */
public final class Pipeline implements AutoCloseable {
    public enum Status { ACCEPTED, DUPLICATE, CONFLICT, BUSY }

    private record Job(Call call, long acceptedNanos) {}
    private static final class State {
        final String hash;
        final CompletableFuture<Void> durable = new CompletableFuture<>();
        final CompletableFuture<Verdict.Result> done = new CompletableFuture<>();
        State(String hash) { this.hash = hash; }
    }

    private final Journal journal;
    private final Auditor auditor;
    private final Breaker breaker;
    private final Map<String, State> states = new ConcurrentHashMap<>();
    private final Map<String, Verdict.Result> latest = new ConcurrentHashMap<>();
    private final BlockingQueue<Job> queue = new LinkedBlockingQueue<>();
    private final Semaphore capacity;
    private final int capacitySize;
    private final List<Thread> workers = new ArrayList<>();
    private final AtomicLong accepted = new AtomicLong(), duplicates = new AtomicLong(), rejected = new AtomicLong(), failures = new AtomicLong();
    private final ConcurrentLinkedQueue<Long> latencies = new ConcurrentLinkedQueue<>(), serviceTimes = new ConcurrentLinkedQueue<>();
    private final List<Job> backlog = new ArrayList<>();
    private volatile boolean running = true;

    public Pipeline(Journal journal, Auditor auditor, Breaker breaker, int workerCount, int queueCapacity) {
        this.journal = journal;
        this.auditor = auditor;
        this.breaker = breaker;
        this.capacitySize = queueCapacity;
        this.capacity = new Semaphore(queueCapacity);
        recover();
        for (int i = 0; i < workerCount; i++) workers.add(Thread.ofPlatform().name("audit-" + i).daemon().start(this::work));
        // Recovered work goes through the same capacity limit as new work.
        for (Job j : backlog) { capacity.acquireUninterruptibly(); queue.add(j); }
        backlog.clear();
    }

    private void recover() {
        Map<String, Call> calls = new LinkedHashMap<>();
        Set<String> audited = new HashSet<>();
        for (Journal.Entry e : journal.recovered()) {
            switch (e.type()) {
                case "ACCEPT" -> {
                    Call c = Call.restore((Map<?, ?>) e.data().get("call"), (String) e.data().get("content_hash"));
                    calls.put(c.callId(), c);
                }
                case "VERDICT" -> {
                    var r = Verdict.Result.fromJson(e.data());
                    audited.add(r.callId());
                    if (r.policyVersion().equals(auditor.policy().version())) {
                        if (!r.policyHash().equals(auditor.policy().hash()))
                            throw new IllegalStateException("policy " + r.policyVersion() + " changed without a version bump");
                        latest.put(r.callId(), r);
                        breaker.record(r.agentVersion(), r.verdict() == Verdict.VIOLATION);
                    }
                }
                case "RELEASE" -> breaker.release((String) e.data().get("agent_version"));
                default -> throw new IllegalStateException("unknown journal entry " + e.type());
            }
        }
        calls.forEach((id, c) -> {
            State s = new State(c.contentHash());
            s.durable.complete(null);
            states.put(id, s);
            if (latest.containsKey(id)) s.done.complete(latest.get(id));
            else if (!audited.contains(id)) backlog.add(new Job(c, System.nanoTime()));
            // Calls audited only under other versions are re-audited explicitly by replay.
        });
    }

    /** Returns ACCEPTED or DUPLICATE only once the call is durable. Waits up to waitMillis for queue space. */
    public Status submit(Call call, long waitMillis) throws InterruptedException {
        State existing = states.get(call.callId());
        if (existing != null) return duplicate(existing, call);
        if (!capacity.tryAcquire(waitMillis, TimeUnit.MILLISECONDS)) { rejected.incrementAndGet(); return Status.BUSY; }
        State mine = new State(call.contentHash());
        existing = states.putIfAbsent(call.callId(), mine);
        if (existing != null) { capacity.release(); return duplicate(existing, call); }
        try {
            journal.append("ACCEPT", Json.obj("content_hash", call.contentHash(), "call", call.toJson()));
        } catch (RuntimeException e) {
            states.remove(call.callId(), mine);
            mine.durable.completeExceptionally(e);
            capacity.release();
            throw e;
        }
        mine.durable.complete(null);
        accepted.incrementAndGet();
        queue.add(new Job(call, System.nanoTime()));
        return Status.ACCEPTED;
    }

    private Status duplicate(State s, Call call) {
        if (!s.hash.equals(call.contentHash())) { rejected.incrementAndGet(); return Status.CONFLICT; }
        s.durable.join();
        duplicates.incrementAndGet();
        return Status.DUPLICATE;
    }

    private void work() {
        while (running) {
            Job job;
            try { job = queue.poll(50, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (job == null) continue;
            long start = System.nanoTime();
            try {
                Verdict.Result r = auditor.audit(job.call());
                journal.append("VERDICT", r.toJson());
                latest.put(r.callId(), r);
                breaker.record(r.agentVersion(), r.verdict() == Verdict.VIOLATION);
                long end = System.nanoTime();
                serviceTimes.add(end - start);
                latencies.add(end - job.acceptedNanos());
                states.get(r.callId()).done.complete(r);
            } catch (Throwable t) {
                // No verdict is published; the ACCEPT entry makes the call pending again after restart.
                failures.incrementAndGet();
                states.get(job.call().callId()).done.completeExceptionally(t);
                System.err.println("audit failed call=" + job.call().callId() + " error=" + t.getClass().getSimpleName());
            } finally {
                capacity.release();
            }
        }
    }

    public CompletableFuture<Verdict.Result> verdictFuture(String callId) {
        State s = states.get(callId);
        return s == null ? null : s.done;
    }

    public Optional<Verdict.Result> verdict(String callId) { return Optional.ofNullable(latest.get(callId)); }

    public void awaitIdle(long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (capacity.availablePermits() < capacitySize) {
            if (System.currentTimeMillis() > deadline) throw new IllegalStateException("pipeline did not drain");
            Thread.sleep(5);
        }
    }

    public Collection<Verdict.Result> results() { return latest.values(); }
    public Breaker breaker() { return breaker; }
    public long failures() { return failures.get(); }
    public List<Long> latencyNanos() { return List.copyOf(latencies); }
    public List<Long> serviceNanos() { return List.copyOf(serviceTimes); }
    public boolean healthy() { return journal.healthy() && workers.stream().allMatch(Thread::isAlive); }

    public void release(String agentVersion) {
        journal.append("RELEASE", Json.obj("agent_version", agentVersion));
        breaker.release(agentVersion);
    }

    public Map<String, Object> metrics() {
        Map<Verdict, Long> by = new EnumMap<>(Verdict.class);
        Map<String, Long> rules = new TreeMap<>();
        long sampled = 0, found = 0, judged = 0;
        for (var r : latest.values()) {
            by.merge(r.verdict(), 1L, Long::sum);
            r.findings().stream().filter(f -> f.outcome() == Verdict.VIOLATION).map(Verdict.Finding::ruleId).distinct()
                    .forEach(id -> rules.merge(id, 1L, Long::sum));
            if (!r.judgeStatus().equals("SKIPPED")) judged++;
            // Only completed judge answers count; failures would otherwise look like "no violation found".
            if (r.route().equals("SAMPLED") && r.judgeStatus().equals("OK")) { sampled++; if (r.verdict() != Verdict.PASS) found++; }
        }
        double[] ci = Stats.wilson(found, sampled);
        List<Long> lat = latencyNanos(), svc = serviceNanos();
        return Json.obj("accepted_since_start", accepted.get(), "audited", latest.size(), "duplicates", duplicates.get(),
                "rejected", rejected.get(), "failures", failures.get(), "queue_depth", queue.size(), "verdicts", by,
                "violations_by_rule", rules, "judge_calls", judged, "quarantined", breaker.quarantined(),
                "sampled_passed", sampled, "sampled_flagged", found, "missed_rate_wilson95", List.of(ci[0], ci[1]),
                "latency_ms_p95", Stats.percentile(lat, 95) / 1e6, "service_ms_p95", Stats.percentile(svc, 95) / 1e6);
    }

    @Override public void close() {
        running = false;
        for (Thread t : workers) try { t.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** Re-audits every stored call under another policy; appends at most one verdict per call and version. */
    public static List<Map<String, Object>> replay(Journal journal, Auditor auditor) throws IOException {
        Map<String, Call> calls = new LinkedHashMap<>();
        Map<String, Verdict> before = new HashMap<>();
        Map<String, Verdict.Result> already = new HashMap<>();
        String version = auditor.policy().version();
        for (var e : journal.recovered()) {
            if (e.type().equals("ACCEPT")) {
                Call c = Call.restore((Map<?, ?>) e.data().get("call"), (String) e.data().get("content_hash"));
                calls.put(c.callId(), c);
            } else if (e.type().equals("VERDICT")) {
                var r = Verdict.Result.fromJson(e.data());
                if (!r.policyVersion().equals(version)) before.put(r.callId(), r.verdict());
                else if (!r.policyHash().equals(auditor.policy().hash())) throw new IllegalStateException("policy changed without a version bump");
                else already.put(r.callId(), r);
            }
        }
        List<Map<String, Object>> changed = new ArrayList<>();
        for (Call c : calls.values()) {
            Verdict.Result r = already.get(c.callId());
            if (r == null) { r = auditor.audit(c); journal.append("VERDICT", r.toJson()); }
            Verdict old = before.get(c.callId());
            if (old != null && old != r.verdict()) changed.add(Json.obj("call_id", c.callId(), "before", old.name(), "after", r.verdict().name()));
        }
        return changed;
    }
}
