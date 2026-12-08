package com.depmap.config;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.depmap.merge.ConfidenceRules;

/**
 * Platform ayarları (Mimari bölüm 9). Değerler application.yml üzerinden ortam değişkenlerinden
 * gelir; varsayılanlar da orada durur, kodda sabit yoktur. Neo4j bağlantısı Spring'in kendi
 * {@code spring.neo4j.*} ayarlarıyla verilir.
 */
@ConfigurationProperties(prefix = "depmap")
public record PlatformProperties(
        Tempo tempo,
        StaticScan staticScan,
        Catalog catalog,
        Analysis analysis,
        Confidence confidence,
        Ingest ingest) {

    public PlatformProperties {
        Objects.requireNonNull(tempo, "depmap.tempo");
        Objects.requireNonNull(staticScan, "depmap.static-scan");
        Objects.requireNonNull(catalog, "depmap.catalog");
        Objects.requireNonNull(analysis, "depmap.analysis");
        Objects.requireNonNull(confidence, "depmap.confidence");
        Objects.requireNonNull(ingest, "depmap.ingest");
        // Kurallar ConfidenceRules'ta tek yerde doğrulanır; geçersiz değer açılışı durdurur.
        toRules(confidence, analysis);
    }

    /** Güven skoru kuralları (Analiz Kuralları bölüm 2 ve 7). */
    public ConfidenceRules confidenceRules() {
        return toRules(confidence, analysis);
    }

    private static ConfidenceRules toRules(Confidence confidence, Analysis analysis) {
        try {
            return new ConfidenceRules(confidence.traceScore(), confidence.manualScore(), confidence.staticScore(),
                    confidence.staleTraceScore(), confidence.frequencyThreshold(), confidence.staleDays(),
                    analysis.certainThreshold());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("depmap.confidence / depmap.analysis.certain-threshold: "
                    + e.getMessage(), e);
        }
    }

    /**
     * TraceAdapter: Tempo adresi, geriye dönük sorgu penceresi, pencerede çekilecek en fazla trace
     * sayısı ve her HTTP isteğinin zaman aşımı.
     */
    public record Tempo(String url, Duration lookback, int searchLimit, Duration timeout) {
        public Tempo {
            Objects.requireNonNull(url, "depmap.tempo.url (TEMPO_URL)");
            requirePositive(lookback, "depmap.tempo.lookback (TEMPO_LOOKBACK)");
            if (searchLimit < 1) {
                throw new IllegalArgumentException(
                        "depmap.tempo.search-limit (TEMPO_SEARCH_LIMIT) en az 1 olmalı: " + searchLimit);
            }
            requirePositive(timeout, "depmap.tempo.timeout (TEMPO_TIMEOUT)");
        }
    }

    /** StaticAdapter: taranacak repo kökü. */
    public record StaticScan(Path repoRoot) {
        public StaticScan {
            Objects.requireNonNull(repoRoot, "depmap.static-scan.repo-root (STATIC_REPO_ROOT)");
        }
    }

    /** Catalog ve Manual adapter dosyaları; katalogda olmayan servise verilecek tier. */
    public record Catalog(Path servicesFile, Path dependenciesFile, int defaultTier) {
        public Catalog {
            Objects.requireNonNull(servicesFile, "depmap.catalog.services-file (SERVICES_YAML_PATH)");
            Objects.requireNonNull(dependenciesFile, "depmap.catalog.dependencies-file (DEPENDENCIES_YAML_PATH)");
            if (defaultTier < 1 || defaultTier > 3) {
                throw new IllegalArgumentException(
                        "depmap.catalog.default-tier (CATALOG_DEFAULT_TIER) 1-3 arasında olmalı: " + defaultTier);
            }
        }
    }

    /** Analiz servisi: varsayılan etki derinliği; güveni bu eşiğe ulaşan kenar KESIN sayılır. */
    public record Analysis(int defaultDepth, int certainThreshold) {
        public Analysis {
            if (defaultDepth < 1) {
                throw new IllegalArgumentException(
                        "depmap.analysis.default-depth (ANALYSIS_DEFAULT_DEPTH) en az 1 olmalı: " + defaultDepth);
            }
        }
    }

    /**
     * Kenar güven skoru: kaynak puanları, sıklık bonusu eşiği (çağrı / pencere) ve TRACE bayatlama
     * süresi (gün). Aralık denetimi {@link ConfidenceRules} içindedir.
     */
    public record Confidence(int traceScore, int manualScore, int staticScore, int staleTraceScore,
            long frequencyThreshold, int staleDays) {
    }

    /** Zamanlayıcı: toplama periyodu, ilk tur gecikmesi ve açma/kapama. */
    public record Ingest(Duration interval, Duration initialDelay, boolean enabled) {
        public Ingest {
            requirePositive(interval, "depmap.ingest.interval (INGEST_INTERVAL)");
            Objects.requireNonNull(initialDelay, "depmap.ingest.initial-delay (INGEST_INITIAL_DELAY)");
            if (initialDelay.isNegative()) {
                throw new IllegalArgumentException(
                        "depmap.ingest.initial-delay (INGEST_INITIAL_DELAY) negatif olamaz: " + initialDelay);
            }
        }
    }

    private static void requirePositive(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isNegative() || value.isZero()) {
            throw new IllegalArgumentException(name + " pozitif olmalı: " + value);
        }
    }
}
