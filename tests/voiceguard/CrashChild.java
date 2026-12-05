package voiceguard;

import java.nio.file.Path;

/** Submits calls with deliberately slow auditing until the parent kills the process. */
public final class CrashChild {
    public static void main(String[] args) throws Exception {
        Judge slow = c -> { Thread.sleep(20); return "{\"verdict\":\"PASS\",\"findings\":[]}"; };
        var j = new Journal(Path.of(args[0]), true);
        var p = new Pipeline(j, new Auditor(Fixtures.policy(), new JudgeClient(slow, 1000, 2), 1.0, 1), new Breaker(1000, 1000, 1), 2, 500);
        for (int i = 0; i < 100000; i++) {
            p.submit(Fixtures.call(Fixtures.base("c" + i)), 5000);
            System.out.println("ACK c" + i);
            System.out.flush();
        }
    }
}
