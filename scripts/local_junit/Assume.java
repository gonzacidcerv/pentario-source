package org.junit;
public final class Assume {
    public static void assumeTrue(String message, boolean value) {
        if (!value) throw new AssumptionViolatedException(message);
    }
}
