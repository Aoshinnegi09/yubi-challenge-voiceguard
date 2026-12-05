package voiceguard;

import voiceguard.Verdict.Finding;
import java.util.*;

/** Rules first, then routing, then (maybe) the judge. The judge can only make a result stricter. */
public final class Auditor {
    private final Policy policy;
    private final JudgeClient judge;
    private final double sampleRate;
    private final long seed;

    public Auditor(Policy policy, JudgeClient judge, double sampleRate, long seed) {
        if (!(sampleRate >= 0 && sampleRate <= 1)) throw new IllegalArgumentException("sample rate must be in [0,1]");
        this.policy = policy;
        this.judge = judge;
        this.sampleRate = sampleRate;
        this.seed = seed;
    }

    public Policy policy() { return policy; }

    /** Pseudo-random but reproducible: depends only on seed, policy version and call id. */
    boolean sampled(String callId) {
        long x = Long.parseUnsignedLong(Text.sha256(seed + "|" + policy.version() + "|" + callId).substring(0, 13), 16);
        return x / (double) (1L << 52) < sampleRate;
    }

    public Verdict.Result audit(Call call) {
        List<Finding> findings;
        try {
            findings = new ArrayList<>(RuleEngine.evaluate(call, policy));
        } catch (RuntimeException | StackOverflowError e) {
            return result(call, Verdict.HUMAN_REVIEW, Verdict.HUMAN_REVIEW, "ENGINE_ERROR", "SKIPPED", List.of());
        }
        Verdict det = RuleEngine.verdictOf(findings);
        if (det == Verdict.VIOLATION) return result(call, det, det, "DETERMINISTIC", "SKIPPED", findings);
        String route = det == Verdict.HUMAN_REVIEW ? "FLAGGED" : sampled(call.callId()) ? "SAMPLED" : "CLEAN";
        if (route.equals("CLEAN")) return result(call, det, det, route, "SKIPPED", findings);
        JudgeClient.Outcome o = judge.review(call, policy);
        findings.addAll(o.findings());
        return result(call, det, det.stricter(o.verdict()), route, o.status(), findings);
    }

    private Verdict.Result result(Call c, Verdict det, Verdict fin, String route, String status, List<Finding> f) {
        return new Verdict.Result(c.callId(), policy.version(), policy.hash(), c.agentVersion(), det, fin, route, status, List.copyOf(f));
    }
}
