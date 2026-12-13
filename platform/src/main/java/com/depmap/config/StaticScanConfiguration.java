package com.depmap.config;

import com.depmap.adapter.staticscan.Detector;
import com.depmap.adapter.staticscan.ServiceScanner;
import com.depmap.adapter.staticscan.StaticAdapter;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * StaticAdapter'ı kurar. Kök listesi boşsa kaynak devre dışıdır: açılış durmaz, uyarı loglanır ve toplama
 * durumuna yazılır. Kökler açılışta denetlenmez; olmayan yol yalnızca toplama turunda FAILED olarak görünür.
 */
@Configuration(proxyBeanMethods = false)
public class StaticScanConfiguration {

    private static final Logger log = LoggerFactory.getLogger(StaticScanConfiguration.class);

    @Bean
    StaticAdapter staticAdapter(PlatformProperties properties) {
        // Yeni bir istemci teknolojisi: Detector'ı uygulayan sınıf yazılır ve bu listeye eklenir.
        List<Detector> detectors = ServiceScanner.defaultDetectors();
        StaticAdapter adapter = new StaticAdapter(properties.staticScan().roots(), new ServiceScanner(detectors),
                Clock.systemUTC());
        if (!adapter.enabled()) {
            adapter.warnings().forEach(log::warn);
        }
        return adapter;
    }
}
