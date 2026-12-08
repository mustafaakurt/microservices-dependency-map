package com.depmap.testbed.account;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Ground truth #7: account → customer. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "customer", url = "${clients.customer.url}")
public interface CustomerClient {

    // Hedef uç başka servisi çağırmaz; account ↔ customer döngüsü bu yüzden sonsuz çağrıya dönmez.
    @GetMapping("/customers/{id}/status")
    CustomerStatus status(@PathVariable("id") String customerId);

    record CustomerStatus(String id, String status) {
    }
}
