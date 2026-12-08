package com.depmap.config;

import com.depmap.adapter.SourceAdapter;
import com.depmap.adapter.catalog.ServiceCatalog;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.ingest.IngestScheduler;
import com.depmap.ingest.IngestService;
import com.depmap.merge.MergeEngine;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Toplama orkestrasyonu: tüm {@link SourceAdapter} bean'leri liste olarak tura girer. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class IngestConfiguration {

    @Bean
    IngestService ingestService(List<SourceAdapter> adapters, MergeEngine mergeEngine, GraphWriter graphWriter,
            ServiceCatalog serviceCatalog, PlatformProperties properties) {
        List<ServiceMeta> services = serviceCatalog.services().stream()
                .map(s -> new ServiceMeta(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList();
        return new IngestService(adapters, mergeEngine, graphWriter, services, serviceCatalog.aliases().asMap(),
                properties.tempo().lookback(), Clock.systemUTC());
    }

    @Bean
    @ConditionalOnProperty(name = "depmap.ingest.enabled", matchIfMissing = true)
    IngestScheduler ingestScheduler(IngestService ingestService) {
        return new IngestScheduler(ingestService);
    }
}
