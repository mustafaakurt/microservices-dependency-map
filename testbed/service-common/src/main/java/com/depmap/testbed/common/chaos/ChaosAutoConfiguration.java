package com.depmap.testbed.common.chaos;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.kafka.listener.RecordInterceptor;

/**
 * Chaos bileşenleri yalnızca demo profilinde yüklenir. Servisler bu modüle bağımlı olmakla yetinir;
 * ek ayar gerekmez.
 */
@AutoConfiguration
@Profile("demo")
public class ChaosAutoConfiguration {

    @Bean
    public ChaosSettings chaosSettings() {
        return new ChaosSettings();
    }

    @Bean
    public ChaosEngine chaosEngine(ChaosSettings settings) {
        return new ChaosEngine(settings);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class Web {

        @Bean
        public ChaosController chaosController(ChaosSettings settings) {
            return new ChaosController(settings);
        }

        @Bean
        public FilterRegistrationBean<ChaosFilter> chaosFilter(ChaosEngine engine) {
            FilterRegistrationBean<ChaosFilter> registration = new FilterRegistrationBean<>(new ChaosFilter(engine));
            // OTel agent sunucu span'ini servlet seviyesinde açar; filtre zincirinin neresinde olduğumuz
            // span'in kapsamını değiştirmez. En sona koymak güvenlik vb. filtrelerin önce çalışmasını sağlar.
            registration.setOrder(Ordered.LOWEST_PRECEDENCE);
            return registration;
        }
    }

    /** spring-kafka sınıf yolunda yoksa (Kafka kullanmayan servis) bu kısım hiç yüklenmez. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RecordInterceptor.class)
    static class Kafka {

        /** Spring Boot, tekil RecordInterceptor bean'ini listener container factory'sine kendisi bağlar. */
        @Bean
        public ChaosRecordInterceptor chaosRecordInterceptor(ChaosEngine engine) {
            return new ChaosRecordInterceptor(engine);
        }
    }
}
