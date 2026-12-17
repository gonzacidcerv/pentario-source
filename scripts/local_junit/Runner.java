package org.pentario.local;

import org.junit.Test;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class Runner {
    public static void main(String[] args) throws Exception {
        int good = 0;
        int bad = 0;
        int skipped = 0;
        for (String className : args) {
            Class<?> clazz = Class.forName(className);
            Object instance = clazz.getConstructor().newInstance();
            for (Method method : clazz.getDeclaredMethods()) {
                Test test = method.getAnnotation(Test.class);
                if (test == null) continue;
                Throwable thrown = null;
                try {
                    method.invoke(instance);
                } catch (InvocationTargetException e) {
                    thrown = e.getCause();
                }
                if (thrown instanceof org.junit.AssumptionViolatedException) {
                    skipped++;
                    System.out.println("SKIP " + clazz.getSimpleName() + "." + method.getName()
                        + " (" + thrown.getMessage() + ")");
                    continue;
                }
                boolean expects = test.expected() != Test.None.class;
                boolean ok = expects ? (thrown != null && test.expected().isInstance(thrown)) : thrown == null;
                if (ok) {
                    good++;
                    System.out.println("PASS " + clazz.getSimpleName() + "." + method.getName());
                } else {
                    bad++;
                    System.err.println("FAIL " + clazz.getSimpleName() + "." + method.getName());
                    if (thrown != null) thrown.printStackTrace();
                    else System.err.println("Missing expected exception " + test.expected().getName());
                }
            }
        }
        System.out.printf("PENTARIO offline core: %d passed, %d skipped, %d failed%n", good, skipped, bad);
        // Some offline audio tests create non-daemon worker threads; all assertions
        // have finished when this runner prints its summary. Exit deterministically.
        System.exit(bad == 0 ? 0 : 1);
    }
}
