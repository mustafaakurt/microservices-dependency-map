package com.depmap.testbed.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Şablondan türeyen örnek servis. Gerçek servisler de bu biçimde, kendi paketlerinde
 * ({@code com.depmap.testbed.<servis>}) durur; chaos ve actuator service-common'dan gelir.
 */
@SpringBootApplication
public class ExampleServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExampleServiceApplication.class, args);
    }
}
