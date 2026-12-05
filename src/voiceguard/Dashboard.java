package voiceguard;

import java.util.*;

/**
 * The reviewer page: a plain, server-rendered report with no JavaScript (the server's CSP forbids it). It refreshes
 * with a meta tag and every dynamic value is HTML-escaped. Verdicts carry a symbol and a word as well as a colour,
 * so nothing depends on colour alone.
 */
public final class Dashboard {
    private Dashboard() {}

    static String esc(Object o) { return String.valueOf(o).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;"); }

    private static final String CSS = """
        :root{--bg:#f7f6f3;--text:#23211e;--muted:#6b675f;--rule:#dedad0;--card:#ffffff;--pass:#2e7d5b;--review:#9a6400;--viol:#b42335;--note:#f1efe8}
        @media (prefers-color-scheme:dark){:root{--bg:#1c1b19;--text:#ece9e1;--muted:#a09b90;--rule:#3a3832;--card:#24231f;--pass:#6cc39c;--review:#e0b25a;--viol:#f08090;--note:#2a2823}}
        *{box-sizing:border-box}
        body{margin:0;background:var(--bg);color:var(--text);font:16px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,Helvetica,Arial,sans-serif}
        main{max-width:860px;margin:0 auto;padding:24px 18px 56px}
        h1{font-size:26px;font-weight:650;margin:0 0 4px}
        h2{font-size:19px;font-weight:650;margin:36px 0 6px}
        h2 .count{color:var(--muted);font-weight:400}
        p{margin:8px 0}
        .lede{color:var(--muted);margin:0 0 20px}
        .muted{color:var(--muted)}
        .mono{font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:14px}
        .notice{margin:16px 0;padding:12px 14px;border-radius:6px;background:var(--note);border-left:4px solid var(--viol)}
        table{width:100%;border-collapse:collapse;margin:10px 0;background:var(--card);border:1px solid var(--rule)}
        th,td{text-align:left;padding:8px 12px;border-bottom:1px solid var(--rule);vertical-align:top}
        tr:last-child th,tr:last-child td{border-bottom:none}
        th{font-weight:500}
        td.n{text-align:right;font-variant-numeric:tabular-nums}
        .split{display:flex;height:12px;border-radius:3px;overflow:hidden;background:var(--rule);margin:10px 0 6px}
        .split span{display:block;height:100%}
        .seg-pass{background:var(--pass)}.seg-review{background:var(--review)}.seg-viol{background:var(--viol)}
        .key{font-size:14px;margin-top:6px}
        .key span{margin-right:18px;white-space:nowrap}
        .pass{color:var(--pass)}.review{color:var(--review)}.viol{color:var(--viol)}
        .case{background:var(--card);border:1px solid var(--rule);border-radius:6px;padding:12px 14px;margin:10px 0}
        .case .head{font-weight:600}
        .case .meta{color:var(--muted);font-size:14px;margin:2px 0 6px}
        .finding{margin:8px 0 0;padding-top:8px;border-top:1px solid var(--rule)}
        blockquote{margin:6px 0 0;padding:4px 0 4px 12px;border-left:3px solid var(--rule);color:var(--muted)}
        .empty{padding:14px;color:var(--muted);border:1px dashed var(--rule);border-radius:6px}
        .gap{height:6px}
        footer{margin-top:40px;padding-top:12px;border-top:1px solid var(--rule);color:var(--muted);font-size:14px}
        @media (max-width:520px){h1{font-size:23px}th,td{padding:7px 9px}}
        """;

    public static String render(Map<String, Object> m, List<Verdict.Result> review, List<Verdict.Result> violations) {
        // Pipeline.metrics() keys this map by the Verdict enum, the JSON form by name: accept both.
        Map<String, Object> by = new HashMap<>();
        map(m.get("verdicts")).forEach((k, v) -> by.put(String.valueOf(k), v));
        long pass = lng(by.get("PASS")), rev = lng(by.get("HUMAN_REVIEW")), vio = lng(by.get("VIOLATION"));
        long audited = pass + rev + vio;
        List<?> quarantined = m.get("quarantined") instanceof List<?> l ? l : List.of();
        long failures = lng(m.get("failures"));

        StringBuilder b = new StringBuilder(8192);
        b.append("<!doctype html><html lang=en><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">")
                .append("<meta http-equiv=refresh content=15><title>VoiceGuard</title><style>").append(CSS).append("</style>")
                .append("<main><h1>VoiceGuard</h1>")
                .append("<p class=lede>Audit monitor for collection calls. Refreshes every 15 seconds. ")
                .append("If the system cannot decide a call, it says so rather than passing it.</p>");

        if (!quarantined.isEmpty()) {
            b.append("<div class=notice role=alert><p><strong>Quarantined agent versions:</strong> ");
            quarantined.forEach(q -> b.append("<span class=mono>").append(esc(q)).append("</span> "));
            b.append("</p><p class=muted>This page only reports quarantine. The dialler has to stop sending calls to these versions. "
                    + "To release one, call POST /agents/{version}/release.</p></div>");
        }
        if (failures > 0) {
            b.append("<div class=notice role=alert><p><strong>").append(failures).append(" audit ").append(failures == 1 ? "failure" : "failures")
                    .append(".</strong> Those calls have no verdict yet. They are retried on restart.</p></div>");
        }

        b.append("<table><tbody>")
                .append(row("Calls audited", audited))
                .append(row("Calls accepted since start", lng(m.get("accepted_since_start"))))
                .append(row("Sent to the judge", lng(m.get("judge_calls"))))
                .append(row("Time to verdict, 95th percentile", fmt(m.get("latency_ms_p95")) + " ms"))
                .append(row("Audit work only, 95th percentile", fmt(m.get("service_ms_p95")) + " ms"))
                .append("</tbody></table>");

        b.append("<h2>Outcomes</h2>");
        if (audited == 0) {
            b.append("<p class=muted>No calls have been audited yet.</p>");
        } else {
            b.append("<div class=split role=img aria-label=\"")
                    .append(pass).append(" passed, ").append(rev).append(" need a person, ").append(vio).append(" violations\">")
                    .append(seg("seg-pass", pass, audited)).append(seg("seg-review", rev, audited)).append(seg("seg-viol", vio, audited))
                    .append("</div>");
        }
        b.append("<div class=key>")
                .append(key("pass", "&#9679;", "Passed", pass, audited))
                .append(key("review", "&#9650;", "Needs a person", rev, audited))
                .append(key("viol", "&#9632;", "Violation", vio, audited))
                .append("</div>");

        Map<?, ?> rules = map(m.get("violations_by_rule"));
        b.append("<h2>Violations by rule</h2>");
        if (rules.isEmpty()) {
            b.append("<p class=muted>No rule violations recorded.</p>");
        } else {
            b.append("<table><tbody>");
            rules.entrySet().stream().sorted((x, y) -> Long.compare(lng(y.getValue()), lng(x.getValue())))
                    .forEach(e -> b.append("<tr><th class=mono>").append(esc(e.getKey())).append("</th><td class=n>")
                            .append(lng(e.getValue())).append("</td></tr>"));
            b.append("</tbody></table>");
        }

        b.append("<h2>How many violations might be missed</h2>").append(estimate(m));

        b.append(section("Waiting for a person", "Calls the system could not decide on. Someone should read these.",
                review, "review", "Nothing waiting for review."));
        b.append(section("Violations", "Rule or judge findings, quoted from the transcript.",
                violations, "viol", "No violations recorded."));

        b.append("<footer>Showing the first 100 of each list. There is no login, so bind this page to localhost. "
                + "The judge is an offline stub, so judge cost is zero. Estimates for a real model are in docs/results.md.</footer>")
                .append("</main>");
        return b.toString();
    }

    private static String estimate(Map<String, Object> m) {
        long n = lng(m.get("sampled_passed")), hit = lng(m.get("sampled_flagged"));
        if (!(m.get("missed_rate_wilson95") instanceof List<?> ci) || ci.size() < 2 || n == 0)
            return "<p class=muted>No sampled calls have been judged yet, so there is no estimate.</p>";
        return "<p>Of " + n + " sampled calls that passed the rules, the judge flagged " + hit + ". "
                + "The 95% range for the share of passing calls that hide a violation is <strong>" + pct(dbl(ci.get(0)))
                + " to " + pct(dbl(ci.get(1))) + "</strong>.</p>"
                + "<p class=muted>This only covers what the judge can see, so treat it as a lower bound on risk, not a guarantee.</p>";
    }

    private static String section(String title, String blurb, List<Verdict.Result> rows, String cls, String emptyText) {
        StringBuilder b = new StringBuilder("<h2>" + esc(title) + " <span class=count>" + rows.size() + "</span></h2><p class=muted>" + esc(blurb) + "</p>");
        if (rows.isEmpty()) return b.append("<div class=empty>").append(esc(emptyText)).append("</div>").toString();
        for (var r : rows) {
            boolean v = r.verdict() == Verdict.VIOLATION;
            b.append("<article class=case><div class=head><span class='").append(v ? "viol" : "review").append("'>")
                    .append(v ? "&#9632; Violation" : "&#9650; Needs a person").append("</span></div>")
                    .append("<div class=meta>Call <span class=mono>").append(esc(r.callId())).append("</span> &middot; agent <span class=mono>")
                    .append(esc(r.agentVersion())).append("</span> &middot; routed ").append(esc(r.route()))
                    .append(" &middot; judge ").append(esc(r.judgeStatus())).append("</div>");
            for (var f : r.findings()) {
                b.append("<div class=finding><span class=mono>").append(esc(f.ruleId())).append("</span> ")
                        .append(esc(f.severity())).append(": ").append(esc(f.reason()));
                if (f.quote() != null) b.append("<blockquote>Turn ").append(f.turn()).append(": &ldquo;").append(esc(f.quote())).append("&rdquo;</blockquote>");
                b.append("</div>");
            }
            b.append("</article>");
        }
        return b.toString();
    }

    private static String row(String label, Object value) {
        return "<tr><th>" + esc(label) + "</th><td class=n>" + (value instanceof Long l ? String.format(Locale.ROOT, "%,d", l) : esc(value)) + "</td></tr>";
    }

    private static String seg(String cls, long n, long total) {
        return n == 0 ? "" : "<span class=" + cls + " style=\"width:" + String.format(Locale.ROOT, "%.2f", 100.0 * n / total) + "%\"></span>";
    }

    private static String key(String cls, String shape, String name, long n, long total) {
        return "<span class=" + cls + ">" + shape + " " + esc(name) + ": " + String.format(Locale.ROOT, "%,d", n) + " ("
                + (total == 0 ? "0.0" : String.format(Locale.ROOT, "%.1f", 100.0 * n / total)) + "%)</span>";
    }

    private static String pct(double d) { return String.format(Locale.ROOT, "%.1f%%", d * 100); }
    private static String fmt(Object o) { return o instanceof Number n ? String.format(Locale.ROOT, "%.1f", n.doubleValue()) : "n/a"; }
    private static long lng(Object o) { return o instanceof Number n ? n.longValue() : 0; }
    private static double dbl(Object o) { return o instanceof Number n ? n.doubleValue() : 0; }
    private static Map<?, ?> map(Object o) { return o instanceof Map<?, ?> m ? m : Map.of(); }
}
