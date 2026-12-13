package com.depmap.adapter.staticscan;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.NodeKind;
import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.EndpointNormalizer;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.TestbedServices;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tarayıcı çekirdeği. Test ortamının kaynak kodu fixture'dır; beklenen ilişkiler config/ground-truth.yaml'dan,
 * alias'lar config/dependencies.yaml'dan gelir. Kapsam dışı yapılar geçici dizindeki örnek dosyalarla sınanır.
 */
class ServiceScannerTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    private final ServiceScanner scanner = new ServiceScanner(ServiceScanner.defaultDetectors());

    @TempDir
    Path tmp;

    // --- test ortamı ---

    @Test
    void testbedServicesYieldEveryStaticGroundTruthRelation() {
        Map<String, String> aliases = TestbedServices.aliases();
        Set<String> expected = GroundTruth.relations().stream()
                .filter(r -> r.expectedSources().contains("STATIC"))
                .map(r -> r.type() + " " + r.from() + " -> " + r.to())
                .collect(Collectors.toSet());

        Set<String> actual = testbedRelations().stream()
                .filter(r -> r.type() != RelationType.EXPOSES && r.type() != RelationType.CALLS_ENDPOINT)
                .map(r -> r.type() + " " + alias(r.from(), aliases) + " -> " + alias(r.to(), aliases))
                .collect(Collectors.toSet());

        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void hiddenDependencyNineIsFoundStatically() {
        GroundTruth.Relation nine = GroundTruth.relations().stream()
                .filter(r -> r.expectedSources().equals(List.of("STATIC"))).findFirst().orElseThrow();

        assertThat(scan(nine.from()).relations()).contains(new RawRelation(RelationType.CALLS,
                NodeRef.service(nine.from()), NodeRef.service(nine.to()), Source.STATIC, NOW));
    }

    @Test
    void serviceNameComesFromApplicationNameAndRecordsAreStatic() {
        for (Path root : TestbedServices.roots()) {
            ScanResult result = scanner.scan(root, NOW);

            assertThat(result.serviceName()).as(root.toString()).isNotBlank();
            assertThat(result.relations()).as(root.toString()).allSatisfy(r -> {
                assertThat(r.source()).isEqualTo(Source.STATIC);
                assertThat(r.observedAt()).isEqualTo(NOW);
                assertThat(r.from()).isEqualTo(NodeRef.service(result.serviceName()));
            });
        }
    }

    @Test
    void feignNameIsKeptRawAndAliasMapsItToCanonicalService() {
        Map<String, String> aliases = TestbedServices.aliases();
        List<String> rawTargets = testbedRelations().stream()
                .filter(r -> r.type() == RelationType.CALLS).map(r -> r.to().name()).toList();

        // S6: Feign adı alias'tır; ham kayıt onu olduğu gibi taşır, kanonik ada çözüm birleştirmenin işidir.
        List<String> aliasTargets = rawTargets.stream().filter(aliases::containsKey)
                .filter(t -> !aliases.get(t).equals(t)).toList();
        assertThat(aliasTargets).isNotEmpty();
        assertThat(aliasTargets).allSatisfy(t -> assertThat(TestbedServices.names()).contains(aliases.get(t)));
    }

    @Test
    void topicsCarryBrokerPrefix() {
        List<NodeRef> topics = testbedRelations().stream().map(RawRelation::to)
                .filter(n -> n.kind() == NodeKind.TOPIC).toList();

        assertThat(topics).isNotEmpty().allSatisfy(t -> assertThat(t.name()).startsWith("kafka:"));
    }

    @Test
    void everyCalledEndpointIsExposedByItsTargetService() {
        Map<String, String> aliases = TestbedServices.aliases();
        List<RawRelation> all = testbedRelations();
        Set<String> exposed = all.stream().filter(r -> r.type() == RelationType.EXPOSES)
                .map(r -> EndpointNormalizer.normalize(r.to().name(), aliases)).collect(Collectors.toSet());
        List<String> called = all.stream().filter(r -> r.type() == RelationType.CALLS_ENDPOINT)
                .map(r -> EndpointNormalizer.normalize(r.to().name(), aliases)).toList();

        assertThat(called).isNotEmpty();
        assertThat(exposed).containsAll(called);
    }

    @Test
    void testbedServicesScanWithoutWarnings() {
        for (Path root : TestbedServices.roots()) {
            assertThat(scanner.scan(root, NOW).warnings()).as(root.toString()).isEmpty();
        }
    }

    // --- genel kalıplar, geçici dizinde ---

    @Test
    void serviceNameIsNotTheFolderName() throws IOException {
        Path root = service("folder-name", "orders", Map.of(), null);

        assertThat(scanner.scan(root, NOW).serviceName()).isEqualTo("orders");
    }

    @Test
    void applicationPropertiesAndPlaceholderInNameAreRead() throws IOException {
        Path root = tmp.resolve("svc");
        write(root.resolve("src/main/resources/application.properties"),
                "spring.application.name=${APP_NAME:billing}\n");

        assertThat(ServiceScanner.isServiceRoot(root)).isTrue();
        assertThat(scanner.scan(root, NOW).serviceName()).isEqualTo("billing");
    }

    @Test
    void folderWithoutApplicationNameIsNotAServiceAndWarns() throws IOException {
        Path root = tmp.resolve("shared-lib");
        write(root.resolve("src/main/java/x/Util.java"), "package x; class Util {}");

        assertThat(ServiceScanner.isServiceRoot(root)).isFalse();
        ScanResult result = scanner.scan(root, NOW);
        assertThat(result.serviceName()).isNull();
        assertThat(result.relations()).isEmpty();
        assertThat(result.warnings()).singleElement().asString().contains("spring.application.name");
    }

    @Test
    void feignClientWithUrlPathAndMethodMappingsSpanningLines() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/StockClient.java", """
                package x;

                import org.springframework.cloud.openfeign.FeignClient;
                import org.springframework.web.bind.annotation.*;

                @FeignClient(
                        name = "stock",
                        url = "${clients.stock.url}",
                        path = "/v1")
                public interface StockClient {

                    @RequestMapping(
                            method = RequestMethod.PUT,
                            value = "/items/{itemNo}")
                    void reserve(@PathVariable("itemNo") String itemNo);

                    @GetMapping(path = {"/items", "/items/all"})
                    String list();

                    @DeleteMapping
                    void clear();
                }
                """), "clients:\n  stock:\n    url: ${STOCK_URL:http://localhost:9000/api}\n");

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.warnings()).isEmpty();
        assertThat(result.relations()).containsExactlyInAnyOrder(
                rel(RelationType.CALLS, NodeRef.service("stock")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock PUT /api/v1/items/{itemNo}")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock GET /api/v1/items")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock GET /api/v1/items/all")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock DELETE /api/v1")));
    }

    @Test
    void commentedOutFeignClientIsNotCounted() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/OldClient.java", """
                package x;

                // @FeignClient(name = "legacy", url = "http://legacy")
                /* @FeignClient(name = "legacy2") */
                public interface OldClient {
                    // @GetMapping("/old")
                    String old();
                }
                """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.relations()).isEmpty();
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void pathFromConstantIsResolvedWhenDeclaredInSameType() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/OrderController.java", """
                package x;

                @RestController
                @RequestMapping(OrderController.BASE)
                public class OrderController {
                    static final String BASE = "/orders";
                    private static final String ONE = "/{id}";

                    @GetMapping(ONE)
                    public String get() { return ""; }
                }
                """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.warnings()).isEmpty();
        assertThat(result.relations()).containsExactly(
                rel(RelationType.EXPOSES, NodeRef.endpoint("orders GET /orders/{id}")));
    }

    @Test
    void pathFromUnresolvableConstantWarnsInsteadOfFailing() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/OrderController.java", """
                package x;

                @RestController
                public class OrderController {
                    @GetMapping(Paths.ORDERS)
                    public String list() { return ""; }

                    @PostMapping("/orders")
                    public String create() { return ""; }
                }
                """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.relations()).containsExactly(
                rel(RelationType.EXPOSES, NodeRef.endpoint("orders POST /orders")));
        assertThat(result.warnings()).singleElement().asString()
                .contains("OrderController.java").contains("Paths.ORDERS");
    }

    @Test
    void controllerClassMappingIsPrefixedAndFeignInterfacesAreNotExposed() throws IOException {
        Path root = service("orders", "orders", Map.of(
                "src/main/java/x/OrderController.java", """
                        package x;

                        @RestController
                        @RequestMapping("/orders/")
                        public class OrderController {
                            @GetMapping
                            public String list() { return ""; }

                            @PatchMapping(value = "{orderNo}")
                            public String patch() { return ""; }

                            public String notMapped() { return ""; }
                        }
                        """,
                "src/main/java/x/StockClient.java", """
                        package x;

                        @FeignClient("stock")
                        public interface StockClient {
                            @GetMapping("/items")
                            String items();
                        }
                        """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.relations()).containsExactlyInAnyOrder(
                rel(RelationType.EXPOSES, NodeRef.endpoint("orders GET /orders")),
                rel(RelationType.EXPOSES, NodeRef.endpoint("orders PATCH /orders/{orderNo}")),
                rel(RelationType.CALLS, NodeRef.service("stock")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock GET /items")));
    }

    @Test
    void kafkaListenerAndTemplateTopicsAreResolvedFromConfig() throws IOException {
        Path root = service("orders", "orders", Map.of(
                "src/main/java/x/Events.java", """
                        package x;

                        @Component
                        public class Events {
                            private final KafkaTemplate<String, String> template;
                            private final String shippedTopic;

                            @Value("${topics.audit}")
                            private String auditTopic;

                            public Events(KafkaTemplate<String, String> template,
                                    @Value("${topics.shipped}") String shippedTopic) {
                                this.template = template;
                                this.shippedTopic = shippedTopic;
                            }

                            @KafkaListener(topics = {"${topics.paid}", "order.cancelled"})
                            public void onPaid(String payload) {
                                template.send(shippedTopic, payload);
                                this.template.send(auditTopic, "k", payload);
                                template.send("order.literal", payload);
                            }
                        }
                        """), "topics:\n  paid: order.paid\n  shipped: order.shipped\n  audit: order.audit\n");

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.warnings()).isEmpty();
        assertThat(result.relations()).containsExactlyInAnyOrder(
                rel(RelationType.CONSUMES, NodeRef.topic("kafka:order.paid")),
                rel(RelationType.CONSUMES, NodeRef.topic("kafka:order.cancelled")),
                rel(RelationType.PUBLISHES, NodeRef.topic("kafka:order.shipped")),
                rel(RelationType.PUBLISHES, NodeRef.topic("kafka:order.audit")),
                rel(RelationType.PUBLISHES, NodeRef.topic("kafka:order.literal")));
    }

    @Test
    void unresolvableKafkaAndFeignConstructsWarnAndOthersAreStillRead() throws IOException {
        Path root = service("orders", "orders", Map.of(
                "src/main/java/x/Events.java", """
                        package x;

                        public class Events {
                            private final KafkaTemplate<String, String> template;

                            Events(KafkaTemplate<String, String> template) { this.template = template; }

                            @KafkaListener(topicPattern = "order\\\\..*")
                            public void onAny(String p) {}

                            @KafkaListener(topics = "${topics.missing}")
                            public void onMissing(String p) {}

                            public void publish(String topic, String p) {
                                template.send(topic, p);
                                template.send(new ProducerRecord<>("x", p));
                            }
                        }
                        """,
                "src/main/java/x/NoNameClient.java", """
                        package x;

                        @FeignClient(url = "${clients.x.url}")
                        public interface NoNameClient {
                            @GetMapping("/x")
                            String x();
                        }
                        """,
                "src/main/java/x/Broken.java", "package x; public class Broken { void m( }",
                "src/main/java/x/StockClient.java", """
                        package x;

                        @FeignClient(name = "stock")
                        public interface StockClient {
                            @GetMapping("/items")
                            String items();
                        }
                        """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.relations()).containsExactlyInAnyOrder(
                rel(RelationType.CALLS, NodeRef.service("stock")),
                rel(RelationType.CALLS_ENDPOINT, NodeRef.endpoint("stock GET /items")));
        assertThat(result.warnings()).hasSize(6)
                .anySatisfy(w -> assertThat(w).contains("Events.java").contains("topicPattern"))
                .anySatisfy(w -> assertThat(w).contains("Events.java").contains("topics.missing"))
                .anySatisfy(w -> assertThat(w).contains("Events.java").contains("send(topic"))
                .anySatisfy(w -> assertThat(w).contains("Events.java").contains("ProducerRecord"))
                .anySatisfy(w -> assertThat(w).contains("NoNameClient.java").contains("name"))
                .anySatisfy(w -> assertThat(w).contains("Broken.java"));
    }

    @Test
    void feignUrlWithUnresolvablePlaceholderKeepsServiceCallAndWarnsForEndpoints() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/StockClient.java", """
                package x;

                @FeignClient(name = "stock", url = "${clients.stock.url}")
                public interface StockClient {
                    @GetMapping("/items")
                    String items();
                }
                """), null);

        ScanResult result = scanner.scan(root, NOW);

        assertThat(result.relations()).containsExactly(rel(RelationType.CALLS, NodeRef.service("stock")));
        assertThat(result.warnings()).singleElement().asString().contains("clients.stock.url");
    }

    @Test
    void profileSpecificConfigFilesAreNotRead() throws IOException {
        Path root = service("orders", "orders", Map.of("src/main/java/x/Listener.java", """
                package x;

                public class Listener {
                    @KafkaListener(topics = "${topics.paid}")
                    public void on(String p) {}
                }
                """), "topics:\n  paid: order.paid\n");
        write(root.resolve("src/main/resources/application-prod.yml"), "topics:\n  paid: prod.order.paid\n");

        assertThat(scanner.scan(root, NOW).relations())
                .containsExactly(rel(RelationType.CONSUMES, NodeRef.topic("kafka:order.paid")));
    }

    @Test
    void sameRelationFromTwoFilesIsReportedOnce() throws IOException {
        String client = """
                package x;

                @FeignClient(name = "stock")
                public interface %s {
                }
                """;
        Path root = service("orders", "orders", Map.of(
                "src/main/java/x/A.java", client.formatted("A"),
                "src/main/java/x/B.java", client.formatted("B")), null);

        assertThat(scanner.scan(root, NOW).relations())
                .containsExactly(rel(RelationType.CALLS, NodeRef.service("stock")));
    }

    // --- yardımcılar ---

    private List<RawRelation> testbedRelations() {
        List<RawRelation> all = new ArrayList<>();
        for (Path root : TestbedServices.roots()) {
            all.addAll(scanner.scan(root, NOW).relations());
        }
        return all;
    }

    private ScanResult scan(String service) {
        return scanner.scan(TestbedServices.DIR.resolve(service), NOW);
    }

    private static String alias(NodeRef ref, Map<String, String> aliases) {
        return ref.kind() == NodeKind.SERVICE ? aliases.getOrDefault(ref.name(), ref.name()) : ref.name();
    }

    private static RawRelation rel(RelationType type, NodeRef to) {
        return new RawRelation(type, NodeRef.service("orders"), to, Source.STATIC, NOW);
    }

    /** {@code folder} altında {@code applicationName} adlı servis; {@code extraYaml} application.yml'e eklenir. */
    private Path service(String folder, String applicationName, Map<String, String> files, String extraYaml)
            throws IOException {
        Path root = tmp.resolve(folder);
        String yaml = "spring:\n  application:\n    name: " + applicationName + "\n"
                + (extraYaml == null ? "" : extraYaml);
        write(root.resolve("src/main/resources/application.yml"), yaml);
        for (Map.Entry<String, String> file : files.entrySet()) {
            write(root.resolve(file.getKey()), file.getValue());
        }
        return root;
    }

    static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
