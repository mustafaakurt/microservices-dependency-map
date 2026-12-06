package com.depmap.testbed.channelapi;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Ground truth #1: channel-api → customer. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "customer", url = "${clients.customer.url}")
public interface CustomerClient {

    // Kanal yanıtı olduğu gibi iletir; alanları customer servisi belirler.
    @GetMapping("/customers/{id}")
    Map<String, Object> customer(@PathVariable("id") String id);
}
