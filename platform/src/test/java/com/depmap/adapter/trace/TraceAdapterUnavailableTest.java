package com.depmap.adapter.trace;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.depmap.testsupport.TempoFixtures;

/**
 * Tempo okunamazsa adapter tipli istisna fırlatır; boş liste dönüp hatayı yutmaz (SourceAdapter
 * sözleşmesi). Durumu FAILED olarak raporlamak çağıranın (ingest, E3) işidir.
 */
class TraceAdapterUnavailableTest {

    private static final Duration LOOKBACK = Duration.ofMinutes(15);

    @Test
    void unreachableTempoIsSourceError() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        TempoClient client = TempoClient.create("http://localhost:" + closedPort, Duration.ofSeconds(2));
        TraceAdapter adapter = new TraceAdapter(client, LOOKBACK, 500, true, Clock.systemUTC());

        assertThatThrownBy(adapter::collect)
                .isInstanceOf(TraceSourceException.class)
                .hasMessageContaining("localhost:" + closedPort);
    }

    @Test
    void searchServerErrorIsSourceError() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withServerError());

        TraceAdapter adapter = new TraceAdapter(new TempoClient(builder.build()), LOOKBACK, 500, true, Clock.systemUTC());

        assertThatThrownBy(adapter::collect).isInstanceOf(TraceSourceException.class).hasMessageContaining("500");
    }

    @Test
    void traceFetchServerErrorIsSourceError() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess("{\"traces\":[{\"traceID\":\"abc\"}]}", MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(TempoFixtures.BASE_URL + "/api/v2/traces/abc"))
                .andRespond(withServerError());

        TraceAdapter adapter = new TraceAdapter(new TempoClient(builder.build()), LOOKBACK, 500, true, Clock.systemUTC());

        assertThatThrownBy(adapter::collect).isInstanceOf(TraceSourceException.class);
    }

    @Test
    void malformedSearchResponseIsSourceError() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(manyTimes(), requestTo(Matchers.startsWith(TempoFixtures.BASE_URL + "/api/search?")))
                .andRespond(withSuccess("<html>proxy hatası</html>", MediaType.TEXT_HTML));

        TraceAdapter adapter = new TraceAdapter(new TempoClient(builder.build()), LOOKBACK, 500, true, Clock.systemUTC());

        assertThatThrownBy(adapter::collect).isInstanceOf(TraceSourceException.class);
    }
}
