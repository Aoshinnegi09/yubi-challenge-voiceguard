package voiceguard;

import voiceguard.Verdict.Finding;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/** Guards a Judge with a timeout, a concurrency cap and strict output validation. Every failure maps to HUMAN_REVIEW. */
public final class JudgeClient implements AutoCloseable {
    public record Outcome(Verdict verdict, String status, List<Finding> findings) {}

    private final Judge judge;
    private final long timeoutMillis;
    private final Semaphore inFlight;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public JudgeClient(Judge judge, long timeoutMillis, int maxInFlight) {
        this.judge = judge;
        this.timeoutMillis = timeoutMillis;
        this.inFlight = new Semaphore(maxInFlight);
    }

    private static Outcome failed(String status) { return new Outcome(Verdict.HUMAN_REVIEW, status, List.of()); }

    public Outcome review(Call call, Policy policy) {
        try {
            if (!inFlight.tryAcquire(timeoutMillis, TimeUnit.MILLISECONDS)) return failed("BUSY");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return failed("INTERRUPTED"); }
        // The permit is released when the task really ends, so judges that ignore interrupts cannot pile up.
        Future<String> f = executor.submit(() -> { try { return judge.complete(call); } finally { inFlight.release(); } });
        try {
            return validate(f.get(timeoutMillis, TimeUnit.MILLISECONDS), call, policy);
        } catch (TimeoutException e) {
            f.cancel(true);
            return failed("TIMEOUT");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed("INTERRUPTED");
        } catch (ExecutionException e) {
            return failed("ERROR");
        } catch (RuntimeException e) {
            return failed("BAD_OUTPUT");
        }
    }

    /** Throws on anything unexpected; one unverifiable quote rejects the whole response. */
    static Outcome validate(String raw, Call call, Policy policy) {
        if (raw == null || !(Json.parse(raw) instanceof Map<?, ?> m) || !m.keySet().equals(Set.of("verdict", "findings")))
            throw new IllegalArgumentException("unexpected shape");
        Verdict v = Verdict.valueOf((String) m.get("verdict"));
        Map<String, Policy.Rule> rules = policy.rules().stream().collect(Collectors.toMap(Policy.Rule::id, r -> r));
        List<Finding> findings = new ArrayList<>();
        for (Object o : (List<?>) m.get("findings")) {
            Map<?, ?> f = (Map<?, ?>) o;
            if (!f.keySet().equals(Set.of("rule_id", "turn", "quote", "reason"))) throw new IllegalArgumentException("unexpected finding shape");
            Policy.Rule rule = rules.get((String) f.get("rule_id"));
            long turn = (Long) f.get("turn");
            String quote = (String) f.get("quote");
            if (rule == null || turn < 0 || turn >= call.turns().size() || quote.strip().length() < 8
                    || !call.turns().get((int) turn).text().contains(quote)) throw new IllegalArgumentException("unverifiable evidence");
            findings.add(new Finding(rule.id(), rule.severity(), v, (int) turn, quote, Masker.mask((String) f.get("reason")), "JUDGE"));
        }
        if (v == Verdict.VIOLATION && findings.isEmpty() || v == Verdict.PASS && !findings.isEmpty())
            throw new IllegalArgumentException("verdict contradicts findings");
        return new Outcome(v, "OK", findings);
    }

    @Override public void close() { executor.shutdownNow(); }
}
