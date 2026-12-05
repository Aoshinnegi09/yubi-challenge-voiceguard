package voiceguard;

import java.util.*;

/** Ordered by strictness: combining two outcomes always keeps the stricter one. */
public enum Verdict {
    PASS, HUMAN_REVIEW, VIOLATION;

    public Verdict stricter(Verdict other) { return compareTo(other) >= 0 ? this : other; }

    /** turn is -1 for metadata findings. */
    public record Finding(String ruleId, String severity, Verdict outcome, int turn, String quote, String reason, String source) {
        Map<String, Object> toJson() {
            return Json.obj("rule_id", ruleId, "severity", severity, "outcome", outcome.name(), "turn", turn, "quote", quote, "reason", reason, "source", source);
        }
        static Finding fromJson(Map<?, ?> m) {
            return new Finding((String) m.get("rule_id"), (String) m.get("severity"), Verdict.valueOf((String) m.get("outcome")),
                    ((Long) m.get("turn")).intValue(), (String) m.get("quote"), (String) m.get("reason"), (String) m.get("source"));
        }
    }

    public record Result(String callId, String policyVersion, String policyHash, String agentVersion, Verdict deterministic,
                         Verdict verdict, String route, String judgeStatus, List<Finding> findings) {
        public Map<String, Object> toJson() {
            return Json.obj("call_id", callId, "policy_version", policyVersion, "policy_hash", policyHash, "agent_version", agentVersion,
                    "deterministic", deterministic.name(), "verdict", verdict.name(), "route", route, "judge_status", judgeStatus,
                    "findings", findings.stream().map(Finding::toJson).toList());
        }
        static Result fromJson(Map<?, ?> m) {
            return new Result((String) m.get("call_id"), (String) m.get("policy_version"), (String) m.get("policy_hash"),
                    (String) m.get("agent_version"), Verdict.valueOf((String) m.get("deterministic")), Verdict.valueOf((String) m.get("verdict")),
                    (String) m.get("route"), (String) m.get("judge_status"),
                    ((List<?>) m.get("findings")).stream().map(f -> Finding.fromJson((Map<?, ?>) f)).toList());
        }
    }
}
