package com.depmap.adapter.trace;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Tempo'nun standart HTTP API'si: arama ({@code /api/search}) ve tek trace okuma
 * ({@code /api/v2/traces/{id}}). Her hata {@link TraceSourceException} olur; tek istisna, arama ile
 * okuma arasında süresi dolan trace'tir (404), o boş döner.
 */
public class TempoClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RestClient rest;

    public TempoClient(RestClient restClient) {
        this.rest = restClient;
    }

    /** Bağlantı ve okuma zaman aşımı ayarlı istemci; açılışta Tempo'ya bağlanmaz. */
    public static TempoClient create(String baseUrl, Duration timeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        return new TempoClient(RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build());
    }

    /** Arama sonucundaki bir trace; başlangıç zamanı yanıtta yoksa null. */
    public record SearchHit(String traceId, Instant startTime) {
    }

    /** Penceredeki trace'ler; Tempo'nun döndürdüğü sırayla. */
    public List<SearchHit> search(String traceQl, Instant start, Instant end, int limit) {
        String body;
        try {
            // TraceQL ({, }, |, =) şablon değişkeni olarak verilir ki değer olarak kodlansın.
            body = rest.get()
                    .uri(b -> b.path("/api/search")
                            .queryParam("q", "{q}")
                            .queryParam("start", start.getEpochSecond())
                            .queryParam("end", end.getEpochSecond())
                            .queryParam("limit", limit)
                            .build(Map.of("q", traceQl)))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            throw failure("arama", e);
        }
        JsonNode traces;
        try {
            traces = body == null ? null : MAPPER.readTree(body).get("traces");
        } catch (JsonProcessingException e) {
            throw new TraceSourceException("Tempo arama yanıtı JSON değil: " + e.getOriginalMessage(), e);
        }
        if (traces == null || !traces.isArray()) {
            throw new TraceSourceException("Tempo arama yanıtında traces listesi yok");
        }
        List<SearchHit> hits = new ArrayList<>();
        for (JsonNode t : traces) {
            String id = t.path("traceID").asText("");
            if (!id.isEmpty()) {
                hits.add(new SearchHit(id, startTime(t.path("startTimeUnixNano").asText(""))));
            }
        }
        return hits;
    }

    private static Instant startTime(String unixNanos) {
        try {
            long nanos = Long.parseLong(unixNanos);
            return Instant.ofEpochSecond(Math.floorDiv(nanos, 1_000_000_000L), Math.floorMod(nanos, 1_000_000_000L));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Trace'in ham JSON'u; trace artık yoksa (404) boş. */
    public Optional<String> fetchTrace(String traceId) {
        try {
            return Optional.ofNullable(rest.get().uri("/api/v2/traces/{id}", traceId).retrieve().body(String.class));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return Optional.empty();
            }
            throw failure("trace okuma (" + traceId + ")", e);
        } catch (RestClientException e) {
            throw failure("trace okuma (" + traceId + ")", e);
        }
    }

    private static TraceSourceException failure(String operation, RestClientException e) {
        String detail = e instanceof RestClientResponseException r
                ? "HTTP " + r.getStatusCode().value() + " " + r.getStatusText()
                : e.getMessage();
        return new TraceSourceException("Tempo " + operation + " başarısız: " + detail, e);
    }
}
