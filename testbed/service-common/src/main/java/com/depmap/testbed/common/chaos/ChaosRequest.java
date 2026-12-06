package com.depmap.testbed.common.chaos;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** POST /admin/chaos gövdesi. Üst gecikme sınırı, yanlış girilen bir değerin servisi kilitlemesini önler. */
public record ChaosRequest(
        @NotNull @Min(0) @Max(60_000) Long latencyMs,
        @NotNull @Min(0) @Max(100) Integer errorRatePercent) {
}
