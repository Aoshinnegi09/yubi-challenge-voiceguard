package voiceguard;

import java.util.*;
import static voiceguard.TestRunner.*;

class DashboardTest {
    private static Verdict.Result result(String id, Verdict v, String quote) {
        var f = new Verdict.Finding("THREAT", "HIGH", v, 2, quote, "reason <b>x</b>", "internal");
        return new Verdict.Result(id, "2027.1", "h", "agent-<1>", v, v, "FLAGGED", "OK", List.of(f));
    }

    private static Map<String, Object> metrics() {
        return Json.obj("accepted_since_start", 10L, "audited", 3L, "duplicates", 1L, "rejected", 0L, "failures", 0L, "queue_depth", 0L,
                "verdicts", Json.obj("PASS", 1L, "HUMAN_REVIEW", 1L, "VIOLATION", 1L), "violations_by_rule", Json.obj("THREAT", 1L),
                "judge_calls", 2L, "quarantined", List.of(), "sampled_passed", 40L, "sampled_flagged", 1L,
                "missed_rate_wilson95", List.of(0.004, 0.13), "latency_ms_p95", 9.5, "service_ms_p95", 3.9);
    }

    /** Transcript text and agent names come from outside, so a hostile value must never become markup. */
    @Test void hostileValuesAreEscaped() {
        String html = Dashboard.render(metrics(), List.of(), List.of(result("c<script>alert(1)</script>", Verdict.VIOLATION, "<img src=x onerror=alert(1)>")));
        check(!html.contains("<script>alert"), "script tag not escaped");
        check(!html.contains("<img src=x"), "img tag not escaped");
        check(!html.contains("agent-<1>"), "agent name not escaped");
        check(html.contains("&lt;img src=x onerror=alert(1)&gt;"), "quote should appear escaped");
        check(!html.contains("<script"), "page must contain no script element at all");
    }

    /** Regression: the live metrics map is keyed by the Verdict enum, and a string-keyed lookup silently showed zeros. */
    @Test void liveEnumKeyedMetricsAreCounted() {
        Map<Verdict, Long> by = new EnumMap<>(Verdict.class);
        by.put(Verdict.PASS, 7L); by.put(Verdict.HUMAN_REVIEW, 2L); by.put(Verdict.VIOLATION, 1L);
        Map<String, Object> m = metrics();
        m.put("verdicts", by);
        String html = Dashboard.render(m, List.of(), List.of());
        check(html.contains(">Calls audited</th><td class=n>10</td>"), "audited total should be 10");
        check(html.contains("Passed: 7 (70.0%)"), "PASS share should be 70.0%");
    }

    @Test void emptyStateRendersWithoutNumbers() {
        Map<String, Object> m = Json.obj("verdicts", Json.obj(), "violations_by_rule", Json.obj(), "quarantined", List.of());
        String html = Dashboard.render(m, List.of(), List.of());
        check(html.contains("Nothing waiting for review."), "missing review empty state");
        check(html.contains("No violations recorded."), "missing violation empty state");
        check(html.contains("no estimate"), "missing estimate empty state");
    }

    @Test void quarantineIsShownAsAnAlert() {
        Map<String, Object> m = metrics();
        m.put("quarantined", List.of("agent-9"));
        String html = Dashboard.render(m, List.of(), List.of());
        check(html.contains("role=alert") && html.contains("agent-9"), "quarantine not surfaced");
    }

    @Test void verdictsUseShapeAndWordNotOnlyColour() {
        String html = Dashboard.render(metrics(), List.of(result("r1", Verdict.HUMAN_REVIEW, "q")), List.of(result("v1", Verdict.VIOLATION, "q")));
        check(html.contains("&#9650; Needs a person") && html.contains("&#9632; Violation"), "verdict markers missing");
    }
}
