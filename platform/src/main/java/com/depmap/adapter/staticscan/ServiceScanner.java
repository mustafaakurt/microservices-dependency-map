package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Problem;
import com.github.javaparser.ast.CompilationUnit;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Tarayıcı çekirdeği: tek bir servis kökünü tarar ve o servisin ham ilişki kayıtlarını üretir. Saf bir
 * fonksiyondur; yalnızca verilen dizini okur, kardeş repo, ortak üst POM veya ortam değişkeni varsaymaz.
 * Servis kimliği klasör adından değil {@code spring.application.name}'den gelir.
 *
 * <p>Kurumda her servis ayrı repoda olduğundan aynı çekirdek CI hattında da çalışabilir; hangi dizinlerin
 * taranacağına karar vermek çağıranın ({@link StaticAdapter}) işidir.
 */
public final class ServiceScanner {

    private static final Path JAVA_SOURCES = Path.of("src", "main", "java");
    private static final Path MAIN = Path.of("src", "main");

    private final List<Detector> detectors;

    public ServiceScanner(List<Detector> detectors) {
        this.detectors = List.copyOf(detectors);
    }

    /** MVP dedektörleri: Feign, Kafka ve sunulan endpoint'ler. */
    public static List<Detector> defaultDetectors() {
        return List.of(new FeignDetector(), new KafkaDetector(), new ExposedEndpointDetector());
    }

    /** Dizin bir servis mi: kendi ayarlarında {@code spring.application.name} var mı. */
    public static boolean isServiceRoot(Path dir) {
        return Files.isDirectory(dir) && SpringConfig.load(dir, new ArrayList<>()).applicationName().isPresent();
    }

    /** Dizin bir proje gibi mi görünüyor ({@code src/main} var); ad yoksa taranmaz ama uyarı hak eder. */
    static boolean looksLikeProject(Path dir) {
        return Files.isDirectory(dir.resolve(MAIN));
    }

    public ScanResult scan(Path serviceRoot, Instant scannedAt) {
        Objects.requireNonNull(serviceRoot, "serviceRoot");
        Objects.requireNonNull(scannedAt, "scannedAt");
        List<String> warnings = new ArrayList<>();
        SpringConfig config = SpringConfig.load(serviceRoot, warnings);
        Optional<String> name = config.applicationName();
        if (name.isEmpty()) {
            warnings.add(serviceRoot + ": " + SpringConfig.APPLICATION_NAME
                    + " bulunamadı (src/main/resources/application.yml|yaml|properties); servis olarak taranmadı");
            return new ScanResult(null, List.of(), warnings);
        }

        List<SourceFile> sources = parseSources(serviceRoot, name.get(), warnings);
        ServiceContext context = new ServiceContext(name.get(), serviceRoot, sources, config, scannedAt);
        Set<RawRelation> relations = new LinkedHashSet<>();
        for (Detector detector : detectors) {
            relations.addAll(detector.detect(context));
        }
        warnings.addAll(context.warnings());
        return new ScanResult(name.get(), new ArrayList<>(relations), warnings);
    }

    private static List<SourceFile> parseSources(Path root, String service, List<String> warnings) {
        Path dir = root.resolve(JAVA_SOURCES);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p)).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(root + " altındaki Java dosyaları listelenemedi", e);
        }
        JavaParser parser = new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17));
        List<SourceFile> result = new ArrayList<>();
        for (Path file : files) {
            Path relative = root.relativize(file);
            String shown = service + ": " + relative.toString().replace('\\', '/');
            try {
                ParseResult<CompilationUnit> parsed = parser.parse(file, StandardCharsets.UTF_8);
                if (parsed.isSuccessful() && parsed.getResult().isPresent()) {
                    result.add(new SourceFile(relative, parsed.getResult().get()));
                } else {
                    String problem = parsed.getProblems().stream().findFirst().map(Problem::getMessage)
                            .map(m -> m.lines().findFirst().orElse(m)).orElse("bilinmeyen hata");
                    warnings.add(shown + " ayrıştırılamadı, atlandı: " + problem);
                }
            } catch (IOException e) {
                warnings.add(shown + " okunamadı, atlandı: " + e.getMessage());
            }
        }
        return result;
    }
}
