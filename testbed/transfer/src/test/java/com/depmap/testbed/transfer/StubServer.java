package com.depmap.testbed.transfer;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * Feign'in gerçekten yapılandırılan adrese gittiğini kanıtlamak için JDK'nın gömülü HTTP sunucusu.
 * Ek bağımlılık (WireMock vb.) gerektirmez. Gecikme, read timeout ayarını sınamak içindir.
 */
final class StubServer {

    private final HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    /** Anahtar: yol (sorgu hariç), değer: dönülecek JSON gövde. */
    StubServer(Map<String, String> responses) {
        this(responses, 0);
    }

    StubServer(Map<String, String> responses, long delayMs) {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            String path = exchange.getRequestURI().getPath();
            requests.add(exchange.getRequestMethod() + " " + (query == null ? path : path + "?" + query));
            exchange.getRequestBody().readAllBytes();
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            String body = responses.get(path);
            byte[] bytes = (body == null ? "{}" : body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(body == null ? 404 : 200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        // Gecikmeli istek, sunucunun durdurulmasını veya diğer istekleri bekletmesin.
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    List<String> requests() {
        return requests;
    }

    void stop() {
        server.stop(0);
    }
}
