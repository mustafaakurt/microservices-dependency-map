package com.depmap.adapter.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.TempoFixtures;

/** Sahte Tempo, testbed'den kaydedilmiş gerçek yanıtları sunar; beklenenler ground-truth.yaml'dan. */
@ExtendWith(OutputCaptureExtension.class)
class TraceAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final Duration LOOKBACK = Duration.ofMinutes(15);
    private static final int LIMIT = 500;

    private final RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();

    private TraceAdapter adapter(int limit) {
        return adapter(limit, true);
    }

    private TraceAdapter adapter(int limit, boolean mostRecent) {
        return new TraceAdapter(new TempoClient(builder.build()), LOOKBACK, limit, mostRecent,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void underLoadFindsTraceRelationsOfGroundTruthButNotStaticOrManualOnes() {
        TempoFixtures.serve(server, "load");

        List<RawRelation> result = adapter(LIMIT).collect();

        List<GroundTruth.Relation> truth = GroundTruth.relations();
        List<GroundTruth.Relation> expected = truth.stream().filter(r -> r.expectedSources().contains("TRACE")).toList();
        List<GroundTruth.Relation> absent = truth.stream().filter(r -> !r.expectedSources().contains("TRACE")).toList();
        assertThat(expected).extracting(GroundTruth.Relation::id)
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 12, 13);
        assertThat(absent).extracting(GroundTruth.Relation::id).containsExactly(9, 14);

        for (GroundTruth.Relation r : expected) {
            assertThat(contains(result, r)).as("ground truth #%d %s -> %s bulunmalı", r.id(), r.from(), r.to()).isTrue();
        }
        for (GroundTruth.Relation r : absent) {
            assertThat(contains(result, r)).as("ground truth #%d %s -> %s bulunmamalı", r.id(), r.from(), r.to())
                    .isFalse();
        }
        assertThat(result).allSatisfy(r -> {
            assertThat(r.source()).isEqualTo(Source.TRACE);
            assertThat(r.metrics().callCount()).isPositive();
            assertThat(r.metrics().errorRate()).isNotNull();
            assertThat(r.metrics().p95Millis()).isNotNull();
        });
        // Trace'te gözlenmeyen ilişki türü üretilmez; servisler arası CALLS ground truth dışına taşmaz.
        assertThat(result).extracting(RawRelation::type).doesNotContain(RelationType.EXPOSES);
        assertThat(result.stream().filter(r -> r.type() == RelationType.CALLS).count()).isEqualTo(8);
    }

    @Test
    void endpointNamesComeFromHttpRouteTemplates() {
        TempoFixtures.serve(server, "load");

        List<String> endpoints = adapter(LIMIT).collect().stream()
                .filter(r -> r.type() == RelationType.CALLS_ENDPOINT)
                .map(r -> r.to().name())
                .toList();

        assertThat(endpoints).contains("customer GET /customers/{id}/status", "account GET /accounts/{id}/balance",
                "transfer POST /transfers");
        assertThat(endpoints).allSatisfy(name -> assertThat(name).doesNotContain("/C1", "/C2", "/A1", "/A3"));
    }

    @Test
    void singleHighAmountTransferMakesHiddenCallVisibleFromTrace() {
        TempoFixtures.serve(server, "high-amount");

        List<RawRelation> result = adapter(LIMIT).collect();

        GroundTruth.Relation hidden = GroundTruth.relations().stream().filter(r -> r.id() == 9).findFirst().orElseThrow();
        assertThat(contains(result, hidden)).as("#9 transfer -> notification TRACE kaynaklı bulunmalı").isTrue();
    }

    @Test
    void searchUsesConfiguredWindowAndLimit() {
        server.expect(once(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andExpect(queryParam("limit", "500"))
                .andExpect(queryParam("start", Long.toString(NOW.minus(LOOKBACK).getEpochSecond())))
                .andExpect(queryParam("end", Long.toString(NOW.getEpochSecond())))
                .andExpect(queryParam("q", Matchers.notNullValue()))
                .andRespond(withSuccess("{\"traces\":[]}", MediaType.APPLICATION_JSON));

        assertThat(adapter(LIMIT).collect()).isEmpty();
        server.verify();
    }

    @Test
    void traceExpiredBetweenSearchAndFetchIsSkipped() {
        Path file = TempoFixtures.traceFiles("high-amount").get(0);
        String liveId = file.getFileName().toString().replace(".json", "");
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess("{\"traces\":[{\"traceID\":\"" + liveId + "\"},{\"traceID\":\"gone\"}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(TempoFixtures.BASE_URL + "/api/v2/traces/" + liveId))
                .andRespond(withSuccess(TempoFixtures.read(file), MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(TempoFixtures.BASE_URL + "/api/v2/traces/gone"))
                .andRespond(withResourceNotFound());

        assertThat(adapter(LIMIT).collect()).isNotEmpty();
    }

    @Test
    void searchBelowLimitLogsNoWarning(CapturedOutput output) {
        TempoFixtures.serve(server, "load");

        adapter(LIMIT).collect();

        assertThat(output).doesNotContain("TEMPO_SEARCH_LIMIT");
    }

    @Test
    void reachingSearchLimitLogsWarning(CapturedOutput output) {
        // Fixture 30 trace içerir: limit 30 iken Tempo tavana dayanmış sayılır, sonuç bir örnektir.
        TempoFixtures.serve(server, "load");

        assertThat(adapter(30).collect()).isNotEmpty();

        assertThat(output).contains("WARN").contains("TEMPO_SEARCH_LIMIT").contains("30");
    }

    @Test
    void reachingSearchLimitAddsIngestWarning() {
        TempoFixtures.serve(server, "load");
        TraceAdapter adapter = adapter(30);

        adapter.collect();

        assertThat(adapter.warnings()).singleElement().asString()
                .startsWith("TRACE: ")
                .contains("(30)")
                .contains("pencerenin bir kısmı görülmemiş olabilir");
    }

    @Test
    void searchBelowLimitHasNoWarning() {
        TempoFixtures.serve(server, "load");
        TraceAdapter adapter = adapter(LIMIT);

        adapter.collect();

        assertThat(adapter.warnings()).isEmpty();
    }

    @Test
    void limitWarningNamesNoServiceOrTopic() {
        TempoFixtures.serve(server, "load");
        TraceAdapter adapter = adapter(30);

        adapter.collect();

        List<String> names = GroundTruth.relations().stream()
                .flatMap(r -> java.util.stream.Stream.of(r.from(), r.to()))
                .distinct()
                .toList();
        assertThat(adapter.warnings()).isNotEmpty().allSatisfy(w -> {
            for (String name : names) {
                assertThat(w).as("uyarıda '%s' geçmemeli", name).doesNotContain(name);
            }
        });
    }

    @Test
    void limitWarningDoesNotCarryOverToNextRound() {
        Path file = TempoFixtures.traceFiles("high-amount").get(0);
        String id = file.getFileName().toString().replace(".json", "");
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess("{\"traces\":[{\"traceID\":\"" + id + "\"}]}", MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(TempoFixtures.BASE_URL + "/api/v2/traces/" + id))
                .andRespond(withSuccess(TempoFixtures.read(file), MediaType.APPLICATION_JSON));
        RestClient client = builder.build();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        TraceAdapter atLimit = new TraceAdapter(new TempoClient(client), LOOKBACK, 1, true, clock);
        atLimit.collect();
        assertThat(atLimit.warnings()).hasSize(1);

        // Aynı adapter, sınıra ulaşılmayan sonraki turda önceki turun uyarısını taşımamalı.
        server.reset();
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess("{\"traces\":[]}", MediaType.APPLICATION_JSON));
        atLimit.collect();
        assertThat(atLimit.warnings()).isEmpty();
    }

    @Test
    void searchAsksTempoForTheMostRecentTracesInTheWindow() {
        // Tempo 2.8 TraceQL sorgu ipucu; /api/search'te ayrı bir URL parametresi yok.
        expectSearch("{ kind = client || kind = producer || kind = consumer } with (most_recent=true)");

        adapter(LIMIT, true).collect();

        server.verify();
    }

    @Test
    void searchWithoutMostRecentSendsThePlainQuery() {
        expectSearch("{ kind = client || kind = producer || kind = consumer }");

        adapter(LIMIT, false).collect();

        server.verify();
    }

    @Test
    void roundLogsReturnedTraceCountTheirAgeSpanAndWhetherTheLimitWasReached(CapturedOutput output) {
        serveSearchHits(NOW.minusSeconds(30), NOW.minusSeconds(600));

        adapter(2).collect();

        assertThat(output).contains("Tempo araması: 2 trace, en yeni 30 sn önce, en eski 600 sn önce, sınır doldu: evet");
    }

    @Test
    void roundBelowTheLimitLogsThatTheLimitWasNotReached(CapturedOutput output) {
        serveSearchHits(NOW.minusSeconds(5), NOW.minusSeconds(120));

        adapter(LIMIT).collect();

        assertThat(output).contains("Tempo araması: 2 trace, en yeni 5 sn önce, en eski 120 sn önce, sınır doldu: hayır");
    }

    @Test
    void emptyRoundLogsNoAges(CapturedOutput output) {
        serveSearchHits();

        adapter(LIMIT).collect();

        assertThat(output).contains("Tempo araması: 0 trace, en yeni -, en eski -, sınır doldu: hayır");
    }

    /** Arama verilen başlangıç zamanlarıyla trace döner; trace okuma 404 (log yalnızca arama sonucuna bakar). */
    private void serveSearchHits(Instant... starts) {
        StringBuilder json = new StringBuilder("{\"traces\":[");
        for (int i = 0; i < starts.length; i++) {
            long nanos = starts[i].getEpochSecond() * 1_000_000_000L + starts[i].getNano();
            json.append(i == 0 ? "" : ",").append("{\"traceID\":\"t").append(i)
                    .append("\",\"startTimeUnixNano\":\"").append(nanos).append("\"}");
        }
        json.append("]}");
        server.expect(once(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess(json.toString(), MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/v2/traces/")))
                .andRespond(withResourceNotFound());
    }

    /** Pencere ve limit ipucundan bağımsız aynı kalır; q kodlanmış geldiği için çözülerek karşılaştırılır. */
    private void expectSearch(String expectedQuery) {
        server.expect(once(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andExpect(request -> assertThat(decodedQueryParam(request.getURI(), "q")).isEqualTo(expectedQuery))
                .andExpect(queryParam("start", String.valueOf(NOW.minus(LOOKBACK).getEpochSecond())))
                .andExpect(queryParam("end", String.valueOf(NOW.getEpochSecond())))
                .andExpect(queryParam("limit", String.valueOf(LIMIT)))
                .andRespond(withSuccess("{\"traces\":[]}", MediaType.APPLICATION_JSON));
    }

    private static String decodedQueryParam(URI uri, String name) {
        String raw = UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(name);
        return raw == null ? null : UriUtils.decode(raw, StandardCharsets.UTF_8);
    }

    private static boolean contains(List<RawRelation> result, GroundTruth.Relation r) {
        return result.stream().anyMatch(x -> x.type() == r.type()
                && x.from().name().equals(r.from())
                && x.to().name().equals(r.to()));
    }
}
