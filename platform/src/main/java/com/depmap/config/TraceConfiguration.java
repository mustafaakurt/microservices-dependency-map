package com.depmap.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.depmap.adapter.trace.TempoClient;
import com.depmap.adapter.trace.TraceAdapter;

/**
 * TraceAdapter'ı kurar. Açılışta Tempo'ya bağlanılmaz: Tempo erişilemese de uygulama kalkar, hata
 * yalnızca toplama anında {@code TraceSourceException} olarak görünür.
 */
@Configuration(proxyBeanMethods = false)
public class TraceConfiguration {

    @Bean
    TraceAdapter traceAdapter(PlatformProperties properties) {
        PlatformProperties.Tempo tempo = properties.tempo();
        return new TraceAdapter(TempoClient.create(tempo.url(), tempo.timeout()), tempo.lookback(),
                tempo.searchLimit(), tempo.mostRecent(), Clock.systemUTC());
    }
}
