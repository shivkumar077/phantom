package io.phantom.connector.manifest;

import jakarta.validation.constraints.Min;

/**
 * Resource bounds enforced on isolated execution jobs.
 */
public record ResourceLimits(
        @Min(100) int cpuMillicores,
        @Min(128) int memoryMb,
        @Min(10) int maxDurationSeconds
) {
}
