package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * STATIC kaynağı (Mimari bölüm 2, 10): ayardaki her kök ya tek bir servistir ya da servis klasörlerini
 * içeren bir üst klasördür (yalnızca bir seviye aşağı bakılır). Her servis {@link ServiceScanner} ile ayrı bir
 * repo gibi taranır; bu yüzden klasörleri tek tek vermek ile üst klasörü vermek aynı kayıtları üretir.
 *
 * <p>Kök listesi boşsa kaynak devre dışıdır ({@link #enabled()}). Verilen bir kök yoksa {@link #collect()}
 * istisna fırlatır ve tur bu kaynağı FAILED işaretler.
 */
public final class StaticAdapter implements SourceAdapter {

    public static final String NOT_CONFIGURED = "STATIC kaynağı yapılandırılmadı";
    private static final String PREFIX = Source.STATIC + ": ";

    private final List<Path> roots;
    private final ServiceScanner scanner;
    private final Clock clock;
    private volatile List<String> warnings;

    public StaticAdapter(List<Path> roots, ServiceScanner scanner, Clock clock) {
        this.roots = List.copyOf(roots);
        this.scanner = Objects.requireNonNull(scanner, "scanner");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.warnings = this.roots.isEmpty()
                ? List.of(NOT_CONFIGURED + " (STATIC_SCAN_ROOTS boş); statik bağımlılıklar haritada yok")
                : List.of();
    }

    @Override
    public Source source() {
        return Source.STATIC;
    }

    @Override
    public boolean enabled() {
        return !roots.isEmpty();
    }

    @Override
    public List<String> warnings() {
        return warnings;
    }

    @Override
    public List<RawRelation> collect() {
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                throw new StaticScanException("tarama kökü bulunamadı veya klasör değil: " + root);
            }
        }
        Instant scannedAt = clock.instant();
        Set<RawRelation> relations = new LinkedHashSet<>();
        List<String> roundWarnings = new ArrayList<>();
        for (Path root : roots) {
            List<Path> services = services(root, roundWarnings);
            if (services.isEmpty() && !ServiceScanner.looksLikeProject(root)) {
                roundWarnings.add(PREFIX + root + " altında servis bulunamadı (spring.application.name olan klasör yok)");
            }
            for (Path service : services) {
                ScanResult result = scanner.scan(service, scannedAt);
                relations.addAll(result.relations());
                result.warnings().forEach(w -> roundWarnings.add(PREFIX + w));
            }
        }
        warnings = List.copyOf(roundWarnings);
        return List.copyOf(relations);
    }

    /** Kökün kendisi servisse o; değilse servis olan alt klasörleri. Adı olmayan proje klasörü uyarı alır. */
    private List<Path> services(Path root, List<String> roundWarnings) {
        if (ServiceScanner.isServiceRoot(root)) {
            return List.of(root);
        }
        if (ServiceScanner.looksLikeProject(root)) {
            scanner.scan(root, clock.instant()).warnings().forEach(w -> roundWarnings.add(PREFIX + w));
            return List.of();
        }
        List<Path> children;
        try (Stream<Path> list = Files.list(root)) {
            children = list.filter(Files::isDirectory).sorted().toList();
        } catch (IOException e) {
            throw new StaticScanException("tarama kökü okunamadı: " + root, e);
        }
        List<Path> services = new ArrayList<>();
        for (Path child : children) {
            if (ServiceScanner.isServiceRoot(child)) {
                services.add(child);
            } else if (ServiceScanner.looksLikeProject(child)) {
                scanner.scan(child, clock.instant()).warnings().forEach(w -> roundWarnings.add(PREFIX + w));
            }
        }
        return services;
    }
}
