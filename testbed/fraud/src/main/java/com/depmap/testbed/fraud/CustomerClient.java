package com.depmap.testbed.fraud;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Ground truth #6: fraud → customer. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "customer", url = "${clients.customer.url}")
public interface CustomerClient {

    // Hedef uç başka servisi çağırmaz; fraud zinciri customer'da biter.
    @GetMapping("/customers/{id}/status")
    CustomerStatus status(@PathVariable("id") String customerId);

    record CustomerStatus(String id, String status) {
    }
}
