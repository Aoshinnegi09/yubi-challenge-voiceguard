package voiceguard;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/** A validated call. Instances only ever hold masked transcript text. */
public record Call(String callId, String agentVersion, String lenderName, Instant startedAt, ZoneId zone, int durationSeconds,
                   Party party, Integer identityVerifiedTurn, boolean outOfHoursAuthorised, Instant optedOutAt,
                   List<String> avoidWindows, List<Instant> priorCalls, boolean recordingPresent, LocalDate retentionUntil,
                   List<Turn> turns, String contentHash) {

    public enum Party { BORROWER, GUARANTOR, THIRD_PARTY, UNKNOWN }
    public enum Speaker { AGENT, CUSTOMER }
    public record Turn(Speaker speaker, String text) {}

    public static final class InvalidCall extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public InvalidCall(String message) { super(message); }
    }

    private static final Set<String> FIELDS = Set.of("call_id", "agent_version", "lender_name", "started_at", "timezone",
            "duration_seconds", "party", "identity_verified_turn", "consent", "prior_calls", "recording", "turns");

    private static final int MAX_RAW = 200_000, MAX_TEXT = 2000;

    /** Validates raw input. Error messages name fields but never echo values. */
    public static Call fromJson(String raw) {
        if (raw.length() > MAX_RAW) throw new InvalidCall("payload too large");
        Object parsed;
        try { parsed = Json.parse(raw); } catch (IllegalArgumentException e) { throw new InvalidCall(e.getMessage()); }
        Map<?, ?> m = map(parsed, "call");
        if (!FIELDS.containsAll(m.keySet())) throw new InvalidCall("unknown field in call");
        Map<?, ?> consent = map(m.get("consent"), "consent");
        Map<?, ?> recording = map(m.get("recording"), "recording");
        List<?> rawTurns = list(m.get("turns"), "turns");
        if (rawTurns.isEmpty() || rawTurns.size() > 500) throw new InvalidCall("turns must hold 1..500 entries");
        List<Turn> turns = new ArrayList<>();
        for (Object o : rawTurns) {
            Map<?, ?> t = map(o, "turn");
            String text = str(t.get("text"), "turn.text");
            String masked = clean(text);
            // Limits apply to the stored (masked) form, so anything accepted can always be reloaded.
            if (text.length() > MAX_TEXT || masked.length() > MAX_TEXT) throw new InvalidCall("turn.text too long");
            if (masked.isBlank()) throw new InvalidCall("turn.text has no visible content");
            turns.add(new Turn(en(Speaker.class, t.get("speaker"), "turn.speaker"), masked));
        }
        Object ivt = m.get("identity_verified_turn");
        Integer verified = ivt == null ? null : (int) integer(ivt, "identity_verified_turn", 0, turns.size() - 1);
        List<String> avoid = new ArrayList<>();
        for (Object o : list(consent.get("avoid_windows"), "consent.avoid_windows")) {
            String w = str(o, "avoid window");
            if (!w.matches("([01]\\d|2[0-3]):[0-5]\\d-([01]\\d|2[0-3]):[0-5]\\d")) throw new InvalidCall("avoid window must be HH:mm-HH:mm");
            avoid.add(w);
        }
        List<Instant> prior = list(m.get("prior_calls"), "prior_calls").stream().map(o -> instant(o, "prior_calls")).toList();
        ZoneId zone;
        try { zone = ZoneId.of(str(m.get("timezone"), "timezone")); } catch (DateTimeException e) { throw new InvalidCall("unknown timezone"); }
        LocalDate retention = null;
        if (recording.get("retention_until") != null) {
            try { retention = LocalDate.parse(str(recording.get("retention_until"), "retention_until")); }
            catch (DateTimeParseException e) { throw new InvalidCall("retention_until must be a date"); }
        }
        String lender = clean(str(m.get("lender_name"), "lender_name"));
        if (lender.isBlank() || lender.length() > 200) throw new InvalidCall("lender_name must hold 1..200 visible characters");
        Call call = new Call(id(m.get("call_id"), "call_id"), id(m.get("agent_version"), "agent_version"), lender, instant(m.get("started_at"), "started_at"), zone,
                (int) integer(m.get("duration_seconds"), "duration_seconds", 0, 14_400),
                en(Party.class, m.get("party"), "party"), verified,
                bool(consent.get("out_of_hours_authorised"), "out_of_hours_authorised"),
                consent.get("opted_out_at") == null ? null : instant(consent.get("opted_out_at"), "opted_out_at"),
                List.copyOf(avoid), prior, bool(recording.get("present"), "recording.present"), retention, List.copyOf(turns),
                Text.sha256(Json.write(canonical(parsed))));
        if (Json.write(call.toJson()).length() > MAX_RAW) throw new InvalidCall("payload too large");
        return call;
    }

    /** Sorts object keys so that serialiser differences do not turn a redelivery into a conflict. */
    private static Object canonical(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> sorted = new TreeMap<>();
            m.forEach((k, v) -> sorted.put((String) k, canonical(v)));
            return sorted;
        }
        return o instanceof List<?> l ? l.stream().map(Call::canonical).toList() : o;
    }

    /** Masked text without unpaired surrogates, which would not survive a UTF-8 round trip. */
    private static String clean(String s) {
        return Masker.mask(new String(s.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Masked representation: the only form that is persisted. */
    public Map<String, Object> toJson() {
        return Json.obj("call_id", callId, "agent_version", agentVersion, "lender_name", lenderName,
                "started_at", startedAt.toString(), "timezone", zone.getId(), "duration_seconds", durationSeconds,
                "party", party.name(), "identity_verified_turn", identityVerifiedTurn,
                "consent", Json.obj("out_of_hours_authorised", outOfHoursAuthorised,
                        "opted_out_at", optedOutAt == null ? null : optedOutAt.toString(), "avoid_windows", avoidWindows),
                "prior_calls", priorCalls.stream().map(Instant::toString).toList(),
                "recording", Json.obj("present", recordingPresent, "retention_until", retentionUntil == null ? null : retentionUntil.toString()),
                "turns", turns.stream().map(t -> Json.obj("speaker", t.speaker().name(), "text", t.text())).toList());
    }

    /** Restores a persisted call, keeping the hash of the original submission. */
    static Call restore(Map<?, ?> stored, String originalHash) {
        Call c = fromJson(Json.write(stored));
        return new Call(c.callId, c.agentVersion, c.lenderName, c.startedAt, c.zone, c.durationSeconds, c.party, c.identityVerifiedTurn,
                c.outOfHoursAuthorised, c.optedOutAt, c.avoidWindows, c.priorCalls, c.recordingPresent, c.retentionUntil, c.turns, originalHash);
    }

    private static Map<?, ?> map(Object o, String f) { if (o instanceof Map<?, ?> m) return m; throw new InvalidCall(f + " must be an object"); }
    private static List<?> list(Object o, String f) { if (o instanceof List<?> l && l.size() <= 1000) return l; throw new InvalidCall(f + " must be an array"); }
    private static String str(Object o, String f) { if (o instanceof String s && !s.isBlank()) return s; throw new InvalidCall(f + " must be a non-empty string"); }
    private static boolean bool(Object o, String f) { if (o instanceof Boolean b) return b; throw new InvalidCall(f + " must be boolean"); }
    private static long integer(Object o, String f, long lo, long hi) {
        if (o instanceof Long n && n >= lo && n <= hi) return n;
        throw new InvalidCall(f + " out of range");
    }
    private static String id(Object o, String f) {
        String s = str(o, f);
        if (!s.matches("[A-Za-z][A-Za-z0-9_.-]{0,63}") || Masker.containsSensitive(s)) throw new InvalidCall(f + " has an invalid or sensitive format");
        return s;
    }
    private static Instant instant(Object o, String f) {
        OffsetDateTime t;
        try { t = OffsetDateTime.parse(str(o, f)); } catch (DateTimeParseException e) { throw new InvalidCall(f + " must be ISO-8601 with offset"); }
        if (t.getYear() < 2000 || t.getYear() > 2100) throw new InvalidCall(f + " year out of range");
        return t.toInstant();
    }
    private static <E extends Enum<E>> E en(Class<E> type, Object o, String f) {
        try { return Enum.valueOf(type, str(o, f)); } catch (IllegalArgumentException e) { throw new InvalidCall(f + " has an unknown value"); }
    }
}
