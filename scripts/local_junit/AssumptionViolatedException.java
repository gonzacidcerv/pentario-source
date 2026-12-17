package org.junit;
/** Local-only mirror of JUnit4's skipped-assumption signal. */
public class AssumptionViolatedException extends RuntimeException {
    public AssumptionViolatedException(String message) { super(message); }
}
