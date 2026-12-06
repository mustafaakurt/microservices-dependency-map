package com.depmap.testbed.transfer;

import java.math.BigDecimal;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Ground truth #4: transfer → account. S6 (alias uyumsuzluğu) için Feign adı bilerek
 * "account-service" yazılır, gerçek servis adı "account"tır; platform bunu
 * config/dependencies.yaml'daki alias ile tek düğüme indirger. Adres application.yml'dedir.
 */
@FeignClient(name = "account-service", url = "${clients.account.url}")
public interface AccountClient {

    // Test Ortamı #4'ün amacı borç/alacaktır; account'ta bu uç olmadığından bakiye ucu kullanılır (bkz. docs/notes/B4.md).
    @GetMapping("/accounts/{id}/balance")
    AccountBalance balance(@PathVariable("id") String accountId);

    record AccountBalance(String accountId, String customerId, BigDecimal balance, String currency) {
    }
}
