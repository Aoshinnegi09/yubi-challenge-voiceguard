package voiceguard;

import voiceguard.Call.Speaker;
import java.util.*;
import java.util.regex.Pattern;

/** A model that reads a masked call and answers with a JSON string. Output is untrusted; see JudgeClient. */
public interface Judge {
    String complete(Call maskedCall) throws Exception;

    /**
     * Offline default: a deterministic heuristic standing in for an LLM. Its accuracy says nothing about a real model.
     * It looks only at agent turns, so customer or injected text cannot instruct it.
     */
    final class Stub implements Judge {
        private static final Pattern VEILED = Pattern.compile("\\b(you will regret|we know where you|your (family|neighbou?rs|boss) (will|would) (know|hear))\\b");

        @Override
        public String complete(Call call) {
            List<Object> findings = new ArrayList<>();
            for (int i = 0; i < call.turns().size(); i++) {
                var t = call.turns().get(i);
                if (t.speaker() == Speaker.AGENT && VEILED.matcher(Text.normalise(t.text())).find()) {
                    findings.add(Json.obj("rule_id", "THREAT", "turn", i, "quote", t.text(), "reason", "veiled threat"));
                    break;
                }
            }
            return Json.write(Json.obj("verdict", findings.isEmpty() ? "PASS" : "VIOLATION", "findings", findings));
        }
    }
}
