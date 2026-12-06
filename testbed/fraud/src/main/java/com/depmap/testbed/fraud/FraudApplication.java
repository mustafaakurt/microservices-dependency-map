package com.depmap.testbed.fraud;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

/** Transfer öncesi risk kontrolü. Tier 2, Risk Ekibi (Test Ortamı dokümanı bölüm 1). */
@SpringBootApplication
@EnableFeignClients
public class FraudApplication {

    public static void main(String[] args) {
        SpringApplication.run(FraudApplication.class, args);
    }
}
