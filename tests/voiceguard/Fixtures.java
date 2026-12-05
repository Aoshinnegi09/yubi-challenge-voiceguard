package voiceguard;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

final class Fixtures {
    static Policy policy() {
        try { return Policy.load(Path.of("policy/policy-2027.3.yaml")); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    /** A compliant call; tests mutate the map. */
    static Map<String, Object> base(String id) {
        return Json.obj("call_id", id, "agent_version", "agent-1", "lender_name", "Acme Finance",
                "started_at", "2027-02-10T11:00:00+05:30", "timezone", "Asia/Kolkata", "duration_seconds", 120L,
                "party", "BORROWER", "identity_verified_turn", 2L,
                "consent", Json.obj("out_of_hours_authorised", false, "opted_out_at", null, "avoid_windows", new ArrayList<>()),
                "prior_calls", new ArrayList<>(),
                "recording", Json.obj("present", true, "retention_until", "2027-08-10"),
                "turns", turns("A:Hello, my name is Asha calling from Acme Finance.", "A:May I confirm your date of birth?",
                        "C:Yes, it is confirmed.", "A:Thank you. Your EMI is overdue. Can we discuss repayment?", "C:I will pay on Friday."));
    }

    static List<Object> turns(String... lines) {
        List<Object> out = new ArrayList<>();
        for (String l : lines) out.add(Json.obj("speaker", l.startsWith("A:") ? "AGENT" : "CUSTOMER", "text", l.substring(2)));
        return out;
    }

    static Call call(Map<String, Object> m) { return Call.fromJson(Json.write(m)); }

    static Map<String, Object> withTurns(String id, String... lines) {
        var m = base(id);
        m.put("turns", turns(lines));
        m.put("identity_verified_turn", 0L);
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> sub(Map<String, Object> m, String key) { return (Map<String, Object>) m.get(key); }

    static Path tempJournal() throws IOException { return Files.createTempDirectory("vg").resolve("audit.log"); }
}
