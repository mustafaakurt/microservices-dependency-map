package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.testsupport.GroundTruthGraph;

/**
 * Risk skoru (Analiz Kuralları bölüm 5 ve 8). Faktör testleri elle kurulan ölçümlerle, sıralama testleri
 * ground truth grafı ve {@code config/services.yaml} tier'larıyla yazılır.
 */
class RiskScorerTest {

    private static final int DEFAULT_TIER = 2;
    private static final int DEFAULT_DEPTH = 5;
    private static final double SPOF_IMPACT_RATIO = 0.70;
    private static final Offset<Double> EPS = within(1e-9);

    /**
     * Servise gelen CALLS kenarlarının callCount toplamı, Kafka hariç (Analiz Kuralları bölüm 4).
     * Kaynak: docs/reports/hafta2-kontrol.md, "DEPENDS_ON kenarları ve ground truth", callCount (tur 1):
     * account = channel-api 122 + transfer 248 + customer 129; customer = channel-api 129 + fraud 248 +
     * account 370; transfer = channel-api 249; fraud = transfer 248; diğerleri 0.
     */
    private static final Map<String, Long> MEASURED_CALL_VOLUMES =
            Map.of("account", 499L, "customer", 747L, "transfer", 249L, "fraud", 248L);

    private final RiskScorer scorer = new RiskScorer(RiskRulesTest.DEFAULTS, DEFAULT_TIER);

    // --- Faktörler (elle kurulan ölçümler; N = 5, N − 1 = 4) ---

    @Test
    void factorsAreNormalizedAsInSection5() {
        RiskAssessment a = find(scorer.score(handMetrics(), handTiers()), "a");

        // E = (3 + 0,5 × 2) / 4; T = tier 1; F = 2 / 4; B = 3 / 3; V = 200 / 200
        assertThat(a.riskBreakdown()).extracting(RiskFactor::factor).containsExactly("E", "T", "F", "B", "V");
        assertThat(a.riskBreakdown()).extracting(RiskFactor::weight).containsExactly(35, 25, 15, 15, 10);
        assertThat(raw(a, "E")).isCloseTo(1.0, EPS);
        assertThat(raw(a, "T")).isCloseTo(1.0, EPS);
        assertThat(raw(a, "F")).isCloseTo(0.5, EPS);
        assertThat(raw(a, "B")).isCloseTo(1.0, EPS);
        assertThat(raw(a, "V")).isCloseTo(1.0, EPS);
        assertThat(a.riskScore()).isCloseTo(92.5, EPS);
        assertThat(a.riskLevel()).isEqualTo(RiskLevel.YUKSEK);

        RiskAssessment b = find(scorer.score(handMetrics(), handTiers()), "b");
        // E = 1 / 4; T = tier 3; F = 1 / 4; B = 1,5 / 3; V = 50 / 200
        assertThat(points(b, "E")).isCloseTo(8.75, EPS);
        assertThat(points(b, "T")).isCloseTo(7.5, EPS);
        assertThat(points(b, "F")).isCloseTo(3.75, EPS);
        assertThat(points(b, "B")).isCloseTo(7.5, EPS);
        assertThat(points(b, "V")).isCloseTo(2.5, EPS);
        assertThat(b.riskScore()).isCloseTo(30.0, EPS);
        assertThat(b.riskLevel()).isEqualTo(RiskLevel.DUSUK);
    }

    @Test
    void factorPointsSumToRiskScore() {
        List<RiskAssessment> result = scorer.score(measuredGroundTruthMetrics(), groundTruthTiers());

        assertThat(result).isNotEmpty().allSatisfy(r -> {
            double sum = 0;
            for (RiskFactor f : r.riskBreakdown()) {
                sum += f.points();
            }
            assertThat(r.riskScore()).isEqualTo(sum);
        });
    }

    @Test
    void pointsAreRawTimesWeightAndNotRounded() {
        RiskAssessment account = find(scorer.score(measuredGroundTruthMetrics(), groundTruthTiers()), "account");

        assertThat(account.riskBreakdown()).allSatisfy(f -> assertThat(f.points()).isEqualTo(f.raw() * f.weight()));
        // E = 6 / 7 kesin etki, potansiyel yok; ham değer 0,857'ye yuvarlanmaz (API gösterirken yuvarlar).
        assertThat(raw(account, "E")).isCloseTo(6.0 / 7.0, EPS);
    }

    @Test
    void noBetweennessAndNoTraceGiveZeroInsteadOfNaN() {
        GraphMetrics metrics = new GraphMetrics(List.of(
                new ServiceMetrics("x", 1, 0, 0.0, 0L, 1, 0, false, false),
                new ServiceMetrics("y", 0, 1, 0.0, 0L, 0, 0, false, false)), List.of());

        RiskAssessment x = find(scorer.score(metrics, Map.of("x", 1, "y", 1)), "x");

        assertThat(raw(x, "B")).isZero();
        assertThat(raw(x, "V")).isZero();
        assertThat(x.riskScore()).isNotNaN();
    }

    @Test
    void singleServiceHasZeroImpactAndFanIn() {
        GraphMetrics metrics = new GraphMetrics(
                List.of(new ServiceMetrics("solo", 0, 0, 0.0, 0L, 0, 0, false, false)), List.of());

        RiskAssessment solo = find(scorer.score(metrics, Map.of("solo", 1)), "solo");

        assertThat(raw(solo, "E")).isZero();
        assertThat(raw(solo, "F")).isZero();
        assertThat(solo.riskScore()).isCloseTo(25.0, EPS);
    }

    @Test
    void serviceWithoutEdgesScoresOnlyFromTier() {
        // Analiz Kuralları bölüm 5: kenarsız serviste E, F, B ve V sıfır; skor yalnızca T'den (tier 3 = 0,3 × 25).
        GraphMetrics metrics = new GraphMetricsCalculator(GroundTruthGraph.CERTAIN_THRESHOLD, SPOF_IMPACT_RATIO,
                DEFAULT_DEPTH).calculate(List.of("isolated"), GroundTruthGraph.full(), MEASURED_CALL_VOLUMES);
        Map<String, Integer> tiers = new HashMap<>(groundTruthTiers());
        tiers.put("isolated", 3);

        RiskAssessment isolated = find(scorer.score(metrics, tiers), "isolated");

        assertThat(points(isolated, "E")).isZero();
        assertThat(points(isolated, "F")).isZero();
        assertThat(points(isolated, "B")).isZero();
        assertThat(points(isolated, "V")).isZero();
        assertThat(isolated.riskScore()).isCloseTo(7.5, EPS);
        assertThat(isolated.riskLevel()).isEqualTo(RiskLevel.DUSUK);
        assertThat(isolated.warnings()).isEmpty();
    }

    // --- Tier eksik ---

    @Test
    void missingTierAssumesDefaultTierTwoAndWarns() {
        Map<String, Integer> tiers = Map.of("a", 1, "b", 3, "d", 2, "e", 2);

        List<RiskAssessment> result = scorer.score(handMetrics(), tiers);

        RiskAssessment c = find(result, "c");
        assertThat(raw(c, "T")).isCloseTo(0.6, EPS);
        assertThat(c.warnings()).hasSize(1);
        assertThat(c.warnings().get(0)).contains("c").contains("tier").contains("2");
        assertThat(find(result, "d").warnings()).isEmpty();
    }

    @Test
    void missingTierUsesConfiguredDefaultTier() {
        RiskScorer tierThreeDefault = new RiskScorer(RiskRulesTest.DEFAULTS, 3);

        RiskAssessment c = find(tierThreeDefault.score(handMetrics(), Map.of()), "c");

        assertThat(raw(c, "T")).isCloseTo(0.3, EPS);
        assertThat(c.warnings()).hasSize(1);
    }

    // --- Konfigürasyon ---

    @Test
    void weightsAndThresholdsComeFromRules() {
        RiskRules impactOnly = new RiskRules(100, 0, 0, 0, 0, 90, 20, 1.0, 0.6, 0.3);

        RiskAssessment b = find(new RiskScorer(impactOnly, DEFAULT_TIER).score(handMetrics(), handTiers()), "b");

        assertThat(b.riskScore()).isCloseTo(25.0, EPS);
        assertThat(b.riskLevel()).isEqualTo(RiskLevel.ORTA);
    }

    // --- Sıralama ---

    @Test
    void resultIsSortedByScoreDescendingThenByName() {
        List<RiskAssessment> result = scorer.score(handMetrics(), handTiers());

        assertThat(result).extracting(RiskAssessment::service).containsExactly("a", "b", "c", "d", "e");
    }

    @Test
    void groundTruthWithMeasuredCallVolumeRanksAccountFirstAndHighCustomerSecond() {
        List<RiskAssessment> result = scorer.score(measuredGroundTruthMetrics(), groundTruthTiers());

        assertThat(result.get(0).service()).isEqualTo("account");
        assertThat(result.get(0).riskLevel()).isEqualTo(RiskLevel.YUKSEK);
        assertThat(result.get(1).service()).isEqualTo("customer");
    }

    /**
     * Çağrı hacmi olmadan (V = 0, trace yok) yapısal faktörler tek başına account'u YUKSEK'e taşımaz ve
     * transfer customer'ın önüne geçer. Ölçülen hacimle sıra ground truth'a döner: V faktörü, graf
     * yapısının göremediği gerçek kullanım yoğunluğunu skora taşıdığı için gereklidir.
     */
    @Test
    void withoutCallVolumeAccountDropsToMediumAndTransferPassesCustomerShowingWhyVIsNeeded() {
        List<RiskAssessment> result = scorer.score(groundTruthMetrics(Map.of()), groundTruthTiers());

        assertThat(result.get(0).service()).isEqualTo("account");
        assertThat(result.get(0).riskLevel()).isEqualTo(RiskLevel.ORTA);
        assertThat(services(result).indexOf("transfer")).isLessThan(services(result).indexOf("customer"));
    }

    // --- Yardımcılar ---

    /** Beş servis; a ve b'nin faktörleri elle hesaplanabilir, c, d, e sıfır ölçümlü. */
    private static GraphMetrics handMetrics() {
        return new GraphMetrics(List.of(
                new ServiceMetrics("a", 2, 0, 3.0, 200L, 3, 2, false, false),
                new ServiceMetrics("b", 1, 1, 1.5, 50L, 1, 0, false, false),
                new ServiceMetrics("c", 0, 1, 0.0, 0L, 0, 0, false, false),
                new ServiceMetrics("d", 0, 1, 0.0, 0L, 0, 0, false, false),
                new ServiceMetrics("e", 0, 1, 0.0, 0L, 0, 0, false, false)), List.of());
    }

    private static Map<String, Integer> handTiers() {
        return Map.of("a", 1, "b", 3, "c", 2, "d", 2, "e", 2);
    }

    private static GraphMetrics measuredGroundTruthMetrics() {
        return groundTruthMetrics(MEASURED_CALL_VOLUMES);
    }

    private static GraphMetrics groundTruthMetrics(Map<String, Long> callVolumes) {
        return new GraphMetricsCalculator(GroundTruthGraph.CERTAIN_THRESHOLD, SPOF_IMPACT_RATIO, DEFAULT_DEPTH)
                .calculate(GroundTruthGraph.full(), callVolumes);
    }

    /** Ground truth servislerinin tier'ları {@code config/services.yaml}'dan. */
    private static Map<String, Integer> groundTruthTiers() {
        return new CatalogAdapter(Path.of("..", "config", "services.yaml")).services().stream()
                .collect(Collectors.toMap(ServiceInfo::name, ServiceInfo::tier));
    }

    private static RiskAssessment find(List<RiskAssessment> result, String service) {
        return result.stream().filter(r -> r.service().equals(service)).findFirst()
                .orElseThrow(() -> new AssertionError("risk sonucunda yok: " + service));
    }

    private static List<String> services(List<RiskAssessment> result) {
        return result.stream().map(RiskAssessment::service).toList();
    }

    private static RiskFactor factor(RiskAssessment r, String code) {
        return r.riskBreakdown().stream().filter(f -> f.factor().equals(code)).findFirst()
                .orElseThrow(() -> new AssertionError("faktör yok: " + code));
    }

    private static double raw(RiskAssessment r, String code) {
        return factor(r, code).raw();
    }

    private static double points(RiskAssessment r, String code) {
        return factor(r, code).points();
    }
}
