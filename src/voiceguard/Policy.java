package voiceguard;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/** A versioned rule set loaded from a restricted YAML subset (see policy/*.yaml). */
public record Policy(String version, String hash, List<Rule> rules) {

    public record Rule(String id, String check, String severity, LocalDate effectiveFrom, String sourceType, String source,
                       Map<String, String> params, List<Pattern> patterns, List<Pattern> reviewPatterns, List<String> nearPhrases) {
        public int intParam(String key) {
            String v = params.get(key);
            if (v == null) throw new IllegalStateException("rule " + id + " is missing " + key);
            return Integer.parseInt(v);
        }
    }

    public static Policy load(Path file) throws IOException { return parse(Files.readString(file)); }

    /**
     * Supported grammar: "version: x", "rules:", "  - id: x", "    key: value", "    key:", "      - 'item'".
     * Anything else is an error, so a mistyped policy fails loudly instead of silently dropping a rule.
     */
    public static Policy parse(String yaml) {
        String version = null;
        List<Map<String, Object>> raw = new ArrayList<>();
        List<String> openList = null;
        int n = 0;
        for (String line : yaml.split("\r?\n")) {
            n++;
            if (line.isBlank() || line.strip().startsWith("#")) continue;
            if (line.startsWith("version: ")) version = scalar(line.substring(9));
            else if (line.equals("rules:")) continue;
            else if (line.startsWith("  - id: ")) { raw.add(new LinkedHashMap<>(Map.of("id", scalar(line.substring(8))))); openList = null; }
            else if (line.startsWith("      - ") && openList != null) openList.add(scalar(line.substring(8)));
            else if (line.matches("    [a-z_]+:.*") && !raw.isEmpty()) {
                int colon = line.indexOf(':');
                String key = line.substring(4, colon), value = line.substring(colon + 1).strip();
                Object stored = value.isEmpty() ? (openList = new ArrayList<>()) : scalar(value);
                if (!value.isEmpty()) openList = null;
                if (raw.get(raw.size() - 1).put(key, stored) != null) throw new IllegalArgumentException("duplicate key at line " + n);
            } else throw new IllegalArgumentException("unsupported policy syntax at line " + n);
        }
        if (version == null || raw.isEmpty()) throw new IllegalArgumentException("policy needs a version and rules");
        List<Rule> rules = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (var m : raw) {
            Map<String, String> params = new LinkedHashMap<>();
            m.forEach((k, v) -> { if (v instanceof String s) params.put(k, s); });
            for (String required : List.of("check", "severity", "effective_from", "source_type", "source"))
                if (!params.containsKey(required)) throw new IllegalArgumentException("rule " + m.get("id") + " lacks " + required);
            if (!Set.of("RBI", "INTERNAL").contains(params.get("source_type"))) throw new IllegalArgumentException("source_type must be RBI or INTERNAL");
            if (!RuleEngine.CHECKS.contains(params.get("check"))) throw new IllegalArgumentException("unknown check " + params.get("check"));
            if (!ids.add(params.get("id"))) throw new IllegalArgumentException("duplicate rule id");
            rules.add(new Rule(params.get("id"), params.get("check"), params.get("severity"), LocalDate.parse(params.get("effective_from")),
                    params.get("source_type"), params.get("source"), Map.copyOf(params), patterns(m.get("patterns")), patterns(m.get("review_patterns")), phrases(m.get("near_phrases"))));
        }
        return new Policy(version, Text.sha256(yaml.replace("\r", "")), List.copyOf(rules));
    }

    private static String scalar(String s) {
        s = s.strip();
        if (s.length() >= 2 && (s.startsWith("'") && s.endsWith("'") || s.startsWith("\"") && s.endsWith("\""))) return s.substring(1, s.length() - 1);
        return s;
    }

    /** Literal prohibited statements, normalised the same way as the transcript so fuzzy matching compares like with like. */
    private static List<String> phrases(Object o) {
        if (!(o instanceof List<?> l)) return List.of();
        return l.stream().map(p -> Text.normalise((String) p)).toList();
    }

    private static List<Pattern> patterns(Object o) {
        if (!(o instanceof List<?> l)) return List.of();
        return l.stream().map(p -> Pattern.compile((String) p)).toList();
    }
}
