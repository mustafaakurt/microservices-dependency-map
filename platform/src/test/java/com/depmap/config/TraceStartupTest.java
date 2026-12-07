package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ServerSocket;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.depmap.adapter.Source;
import com.depmap.adapter.trace.TraceAdapter;
import com.depmap.adapter.trace.TraceSourceException;

/** Tempo açılışta denenmez: erişilemese de uygulama kalkar, hata yalnızca toplama anında görünür. */
class TraceStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);

    @Test
    void contextStartsWhenTempoIsUnreachableAndCollectFails() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        runner.withPropertyValues("TEMPO_URL=http://localhost:" + closedPort, "TEMPO_TIMEOUT=2s").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            TraceAdapter adapter = ctx.getBean(TraceAdapter.class);
            assertThat(adapter.source()).isEqualTo(Source.TRACE);
            assertThatThrownBy(adapter::collect).isInstanceOf(TraceSourceException.class);
        });
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    @Import(TraceConfiguration.class)
    static class Config {
    }
}
