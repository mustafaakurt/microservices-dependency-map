package com.depmap.testbed.transfer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

/** Transfer akışını yönetir. Tier 1, Ödemeler Ekibi (Test Ortamı dokümanı bölüm 1). */
@SpringBootApplication
@EnableFeignClients
public class TransferApplication {

    public static void main(String[] args) {
        SpringApplication.run(TransferApplication.class, args);
    }
}
