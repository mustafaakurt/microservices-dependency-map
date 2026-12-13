package com.depmap.adapter.staticscan;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/** Tarayıcı çekirdeği: tek bir servis kökünü tarar. */
public final class ServiceScanner {

    public ServiceScanner(List<Detector> detectors) {
    }

    public static List<Detector> defaultDetectors() {
        return List.of();
    }

    public static boolean isServiceRoot(Path dir) {
        return false;
    }

    public ScanResult scan(Path serviceRoot, Instant scannedAt) {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }
}
