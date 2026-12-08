package com.depmap.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceCatalog;
import com.depmap.adapter.manual.ManualAdapter;

/**
 * Katalog ve manuel bağımlılık dosyalarını açılışta yükler. Bean'ler tembel değildir: geçersiz
 * dosya (tier, alias çatışması, bozuk YAML) context'in kalkmasını engeller.
 */
@Configuration(proxyBeanMethods = false)
public class CatalogConfiguration {

    @Bean
    CatalogAdapter catalogAdapter(PlatformProperties properties) {
        return new CatalogAdapter(properties.catalog().servicesFile());
    }

    @Bean
    ManualAdapter manualAdapter(PlatformProperties properties, CatalogAdapter catalogAdapter) {
        return new ManualAdapter(properties.catalog().dependenciesFile(), catalogAdapter.services(), Clock.systemUTC());
    }

    @Bean
    ServiceCatalog serviceCatalog(PlatformProperties properties, CatalogAdapter catalogAdapter,
            ManualAdapter manualAdapter) {
        return new ServiceCatalog(catalogAdapter.services(), manualAdapter.aliases(), properties.catalog().defaultTier());
    }
}
