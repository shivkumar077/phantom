package io.phantom.execution.runnermanager.testing;

import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;

/**
 * Enforces that only JAVA_UNIT_TEST is executable in Milestone 7.
 */
public final class JavaUnitTestProfileGuard {

    private JavaUnitTestProfileGuard() {
    }

    public static void assertSupported(RunnerExecutionProfile profile) {
        if (profile != RunnerExecutionProfile.JAVA_UNIT_TEST) {
            throw new UnsupportedOperationException(
                    "Execution profile " + profile + " is not yet implemented; only JAVA_UNIT_TEST is supported");
        }
    }
}
