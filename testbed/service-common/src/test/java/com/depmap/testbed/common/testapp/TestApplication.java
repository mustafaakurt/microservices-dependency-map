package com.depmap.testbed.common.testapp;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kütüphaneyi bir servis gibi ayağa kaldırmak için asgari uygulama. Chaos paketinin dışında durur;
 * gerçek servisler gibi chaos bileşenlerini paket taramasıyla değil auto-configuration ile alır.
 */
@SpringBootApplication
public class TestApplication {

    @RestController
    static class PingController {
        @GetMapping("/api/ping")
        String ping() {
            return "pong";
        }
    }
}
