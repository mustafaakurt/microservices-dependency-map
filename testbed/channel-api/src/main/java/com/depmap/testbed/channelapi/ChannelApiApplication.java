package com.depmap.testbed.channelapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

/** Mobil/internet bankacılığın giriş noktası. Tier 1, Kanallar Ekibi (Test Ortamı dokümanı bölüm 1). */
@SpringBootApplication
@EnableFeignClients
public class ChannelApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChannelApiApplication.class, args);
    }
}
