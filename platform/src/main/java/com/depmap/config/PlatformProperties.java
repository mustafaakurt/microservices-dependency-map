package com.depmap.config;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.depmap.analysis.RiskRules;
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
        Ingest ingest,
        Risk risk,
        Api api) {

    public PlatformProperties {
        Objects.requireNonNull(tempo, "depmap.tempo");
        Objects.requireNonNull(staticScan, "depmap.static-scan");
        Objects.requireNonNull(catalog, "depmap.catalog");
        Objects.requireNonNull(analysis, "depmap.analysis");
        Objects.requireNonNull(confidence, "depmap.confidence");
        Objects.requireNonNull(ingest, "depmap.ingest");
        Objects.requireNonNull(risk, "depmap.risk");
        // CORS_ALLOWED_ORIGINS boş verilince Spring grubu hiç bağlamaz; boş liste gibi davranılır.
        api = api == null ? new Api(List.of()) : api;
        // Kurallar ConfidenceRules'ta tek yerde doğrulanır; geçersiz değer açılışı durdurur.
        toRules(confidence, analysis);
        toRiskRules(risk);
    }

    /** Güven skoru kuralları (Analiz Kuralları bölüm 2 ve 7). */
    public ConfidenceRules confidenceRules() {
        return toRules(confidence, analysis);
    }

    /** Risk skoru kuralları (Analiz Kuralları bölüm 5 ve 7); varsayılan tier {@code catalog().defaultTier()}. */
    public RiskRules riskRules() {
        return toRiskRules(risk);
    }

    private static RiskRules toRiskRules(Risk risk) {
        Risk.Weights w = risk.weights();
        try {
            return new RiskRules(w.impact(), w.tier(), w.fanIn(), w.betweenness(), w.callVolume(),
                    risk.levels().high(), risk.levels().medium(),
                    risk.tierFactors().tier1(), risk.tierFactors().tier2(), risk.tierFactors().tier3());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("depmap.risk: " + e.getMessage(), e);
        }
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
     * sayısı, aramanın en yeni trace'leri isteyip istemediği ve her HTTP isteğinin zaman aşımı.
     */
    public record Tempo(String url, Duration lookback, int searchLimit, boolean mostRecent, Duration timeout) {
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

    /**
     * StaticAdapter: taranacak servis kökleri. Her yol tek bir servis ya da servis klasörlerini içeren bir
     * üst klasördür. Boş liste geçerlidir: kaynak devre dışı kalır ve uyarı verilir.
     */
    public record StaticScan(List<Path> roots) {
        public StaticScan {
            roots = roots == null ? List.of() : List.copyOf(roots);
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

    /** REST API: arayüzün tarayıcıdan erişebileceği kaynaklar (CORS). Boş liste CORS'u kapatır. */
    public record Api(List<String> corsAllowedOrigins) {
        public Api {
            corsAllowedOrigins = corsAllowedOrigins == null ? List.of()
                    : corsAllowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toList();
        }
    }

    /**
     * Analiz servisi: varsayılan etki derinliği ve istek başına izin verilen en büyük derinlik; güveni bu
     * eşiğe ulaşan kenar KESIN sayılır; kesin etkisi diğer servislerin bu oranına ulaşan servis SPOF adayıdır.
     */
    public record Analysis(int defaultDepth, int maxDepth, int certainThreshold, double spofImpactRatio) {
        public Analysis {
            if (defaultDepth < 1) {
                throw new IllegalArgumentException(
                        "depmap.analysis.default-depth (ANALYSIS_DEFAULT_DEPTH) en az 1 olmalı: " + defaultDepth);
            }
            if (maxDepth < defaultDepth) {
                throw new IllegalArgumentException("depmap.analysis.max-depth (ANALYSIS_MAX_DEPTH) varsayılan "
                        + "derinlikten (" + defaultDepth + ") küçük olamaz: " + maxDepth);
            }
            if (!(spofImpactRatio > 0 && spofImpactRatio <= 1)) {
                throw new IllegalArgumentException(
                        "depmap.analysis.spof-impact-ratio (SPOF_IMPACT_RATIO) 0'dan büyük ve en fazla 1 olmalı: "
                                + spofImpactRatio);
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

    /** Risk skoru: faktör ağırlıkları, seviye eşikleri ve tier katsayıları. */
    public record Risk(Weights weights, Levels levels, TierFactors tierFactors) {
        public Risk {
            Objects.requireNonNull(weights, "depmap.risk.weights");
            Objects.requireNonNull(levels, "depmap.risk.levels");
            Objects.requireNonNull(tierFactors, "depmap.risk.tier-factors");
        }

        /** E, T, F, B, V ağırlıkları. */
        public record Weights(int impact, int tier, int fanIn, int betweenness, int callVolume) {
        }

        /** YUKSEK ve ORTA alt sınırları. */
        public record Levels(double high, double medium) {
        }

        /** Tier 1, 2 ve 3'ün T faktörü değerleri. */
        public record TierFactors(double tier1, double tier2, double tier3) {
        }
    }

    private static void requirePositive(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isNegative() || value.isZero()) {
            throw new IllegalArgumentException(name + " pozitif olmalı: " + value);
        }
    }
}
