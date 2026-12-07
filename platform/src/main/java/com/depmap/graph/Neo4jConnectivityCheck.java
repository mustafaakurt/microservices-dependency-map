package com.depmap.graph;

import org.neo4j.driver.Driver;
import org.neo4j.driver.exceptions.AuthenticationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.neo4j.Neo4jProperties;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Açılışta Neo4j'ye bir kez bağlanmayı dener ve başarısızlığı anlaşılır biçimde loglar.
 *
 * <p>Uygulamayı durdurmaz: Neo4j sonradan kalkınca sürücü kendiliğinden bağlanır. Sürekli
 * durum bilgisi health/readiness'tan okunur; bu sınıf yalnızca ilk teşhisi kolaylaştırır.
 */
@Component
public class Neo4jConnectivityCheck {

    private static final Logger log = LoggerFactory.getLogger(Neo4jConnectivityCheck.class);

    private final Driver driver;
    private final Neo4jProperties properties;

    public Neo4jConnectivityCheck(Driver driver, Neo4jProperties properties) {
        this.driver = driver;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void verifyOnStartup() {
        check();
    }

    /** Bağlantı kurulabiliyorsa true döner; kurulamıyorsa hatayı loglar ve false döner. */
    public boolean check() {
        try {
            driver.verifyConnectivity();
            log.info("Neo4j bağlantısı kuruldu: {}", properties.getUri());
            return true;
        } catch (AuthenticationException e) {
            log.error("Neo4j kimlik doğrulaması başarısız (uri={}). "
                            + "NEO4J_USERNAME ve NEO4J_PASSWORD değerlerini kontrol edin; "
                            + "parola .env içindeki NEO4J_PASSWORD ile aynı olmalı. "
                            + "Uygulama açık kalıyor, readiness DOWN. Neden: {}",
                    properties.getUri(), e.getMessage());
            return false;
        } catch (RuntimeException e) {
            log.error("Neo4j'ye bağlanılamadı (uri={}). "
                            + "Neo4j çalışıyor mu (docker compose up -d neo4j)? "
                            + "Adres yanlışsa NEO4J_URI ortam değişkenini düzeltin. "
                            + "Uygulama açık kalıyor, readiness DOWN. Neden: {}",
                    properties.getUri(), e.getMessage());
            return false;
        }
    }
}
