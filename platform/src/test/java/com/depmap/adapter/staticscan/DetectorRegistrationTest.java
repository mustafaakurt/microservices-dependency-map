package com.depmap.adapter.staticscan;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.testsupport.TestbedServices;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Yeni bir istemci teknolojisi, tarayıcıya dokunmadan yeni bir {@link Detector} kaydıyla eklenir. */
class DetectorRegistrationTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    /** Örn. kurum fazındaki RestTemplate dedektörünün yerini tutar: her servisin her dosyası için bir kayıt. */
    static final class FakeDetector implements Detector {
        final List<String> seenServices = new ArrayList<>();

        @Override
        public List<RawRelation> detect(ServiceContext context) {
            seenServices.add(context.serviceName());
            context.warn("sahte dedektör çalıştı");
            return List.of(context.relation(RelationType.CALLS, NodeRef.service("fake-target")));
        }
    }

    @Test
    void registeredDetectorRunsAlongsideDefaultDetectors() {
        Path transfer = TestbedServices.DIR.resolve("transfer");
        ScanResult defaults = new ServiceScanner(ServiceScanner.defaultDetectors()).scan(transfer, NOW);
        FakeDetector fake = new FakeDetector();
        List<Detector> detectors = new ArrayList<>(ServiceScanner.defaultDetectors());
        detectors.add(fake);

        ScanResult result = new ServiceScanner(detectors).scan(transfer, NOW);

        assertThat(fake.seenServices).containsExactly(defaults.serviceName());
        assertThat(result.relations()).containsAll(defaults.relations())
                .contains(new RawRelation(RelationType.CALLS, NodeRef.service(defaults.serviceName()),
                        NodeRef.service("fake-target"), Source.STATIC, NOW))
                .hasSize(defaults.relations().size() + 1);
        assertThat(result.warnings()).anySatisfy(w -> assertThat(w).contains("sahte dedektör çalıştı"));
    }

    @Test
    void defaultDetectorsAreFeignKafkaAndExposedEndpoints() {
        assertThat(ServiceScanner.defaultDetectors()).extracting(d -> d.getClass().getSimpleName())
                .containsExactlyInAnyOrder("FeignDetector", "KafkaDetector", "ExposedEndpointDetector");
    }
}
