package com.depmap.testbed.customer;

import java.math.BigDecimal;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Ground truth #8: customer → account. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "account", url = "${clients.account.url}")
public interface AccountClient {

    // Hedef uç başka servisi çağırmaz; customer ↔ account döngüsü bu yüzden sonsuz çağrıya dönmez.
    @GetMapping("/accounts/summary")
    AccountSummary summary(@RequestParam("customerId") String customerId);

    record AccountSummary(String customerId, int accountCount, BigDecimal totalBalance, String currency) {
    }
}
