package voiceguard;

import java.lang.reflect.*;
import java.util.*;

/** Minimal runner so tests need nothing beyond a JDK. */
public final class TestRunner {
    public static void main(String[] args) throws Exception {
        int passed = 0;
        List<String> failed = new ArrayList<>();
        for (Class<?> c : List.of(RuleTest.class, PrivacyTest.class, InvariantTest.class, FeatureTest.class, DashboardTest.class, HeldOutTest.class, LearnedLayerTest.class, Policy5Test.class, SealedTest.class, Sealed2Test.class)) {
            for (Method m : Arrays.stream(c.getDeclaredMethods()).filter(m -> m.isAnnotationPresent(Test.class)).sorted(Comparator.comparing(Method::getName)).toList()) {
                var ctor = c.getDeclaredConstructor();
                ctor.setAccessible(true);
                m.setAccessible(true);
                String name = c.getSimpleName() + "." + m.getName();
                try { m.invoke(ctor.newInstance()); passed++; System.out.println("ok   " + name); }
                catch (InvocationTargetException e) { failed.add(name); System.out.println("FAIL " + name + " : " + e.getCause()); }
            }
        }
        System.out.println(passed + " passed, " + failed.size() + " failed");
        System.exit(failed.isEmpty() ? 0 : 1);
    }

    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    static void eq(Object expected, Object actual) {
        check(Objects.equals(expected, actual), "expected " + expected + " but was " + actual);
    }
}
