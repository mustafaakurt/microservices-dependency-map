package com.depmap.config;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** REST API'nin web ayarları: arayüz başka bir kaynaktan çalıştığı için CORS (sözleşme bölüm 1). */
@Configuration(proxyBeanMethods = false)
public class ApiWebConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ApiWebConfiguration.class);

    @Bean
    WebMvcConfigurer apiCorsConfigurer(PlatformProperties properties) {
        List<String> origins = properties.api().corsAllowedOrigins();
        if (origins.isEmpty()) {
            log.info("CORS_ALLOWED_ORIGINS boş: API'ye yalnızca aynı kaynaktan erişilebilir");
        }
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                if (!origins.isEmpty()) {
                    // Sözleşmedeki uçlar yalnızca GET ve POST kullanır; istek gövdesi ve kimlik bilgisi yoktur.
                    registry.addMapping("/api/v1/**")
                            .allowedOrigins(origins.toArray(String[]::new))
                            .allowedMethods("GET", "POST");
                }
            }
        };
    }
}
