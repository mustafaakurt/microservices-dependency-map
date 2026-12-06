package com.depmap.testbed.transfer;

import java.math.BigDecimal;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** Ground truth #5: transfer → fraud. Adres application.yml'dedir. */
@FeignClient(name = "fraud", url = "${clients.fraud.url}")
public interface FraudClient {

    @PostMapping("/fraud/check")
    FraudDecision check(@RequestBody FraudCheck request);

    record FraudCheck(String customerId, BigDecimal amount) {
    }

    record FraudDecision(String customerId, String decision, String reason) {
    }
}
