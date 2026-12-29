package dev.bloodnative.tour;

import org.junit.runner.*;
import org.junit.runner.manipulation.Filter;
import org.junit.runner.notification.Failure;

/** Runs only the tests that were asked for. */
public final class RunOne {
    public static void main(String[] names) {
        java.util.List<String> want = java.util.Arrays.asList(names);
        Result r = new JUnitCore().run(Request.aClass(Screens.class).filterWith(new Filter() {
            @Override public boolean shouldRun(Description d) { return d.isSuite() || want.contains("all") || want.stream().anyMatch(w -> d.getMethodName().equals(w)); }
            @Override public String describe() { return want.toString(); }
        }));
        for (Failure f : r.getFailures()) System.out.println(f.getDescription() + "\n" + f.getTrace());
        System.out.println(r.getRunCount() + " run, " + r.getFailureCount() + " failed, " + r.getRunTime() / 1000 + " s");
        System.exit(r.wasSuccessful() ? 0 : 1);
    }
}
