package org.junit;

/** Minimal API exclusively for offline core smoke tests; Gradle still uses real JUnit 4. */
public class Assert {
    public static void assertEquals(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError("Expected " + expected + " but got " + actual);
    }
    public static void assertEquals(String message, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(message + ": expected " + expected + " but got " + actual);
    }
    public static void assertTrue(String message, boolean value) {
        if (!value) throw new AssertionError(message);
    }
    public static void assertFalse(String message, boolean value) {
        if (value) throw new AssertionError(message);
    }
    /** Mirrors real JUnit 4: comparing floating point values without delta is an error. */
    @Deprecated
    public static void assertEquals(double expected, double actual) {
        throw new AssertionError("Use assertEquals(expected, actual, delta) to compare floating-point numbers");
    }
    public static void assertEquals(double expected, double actual, double delta) {
        if (Double.isNaN(expected) != Double.isNaN(actual) || Math.abs(expected - actual) > delta)
            throw new AssertionError("Expected " + expected + " but got " + actual);
    }
    public static void assertTrue(boolean value) {
        if (!value) throw new AssertionError("Expected true");
    }
    public static void assertNotEquals(Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual))
            throw new AssertionError("Expected different values but got " + actual);
    }
    public static void fail(String message) {
        throw new AssertionError(message);
    }
    public static void assertNull(Object actual) {
        if (actual != null) throw new AssertionError("Expected null but got " + actual);
    }
}
