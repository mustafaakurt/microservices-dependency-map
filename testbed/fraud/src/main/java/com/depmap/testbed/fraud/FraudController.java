package com.depmap.testbed.fraud;

import feign.FeignException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Risk kontrolü: müşteri profilini customer'dan alır (#6). Kural bilerek basittir; amaç çağrının trace'te görünmesi. */
@RestController
public class FraudController {

    private static final String ACTIVE = "ACTIVE";

    record FraudCheck(@NotBlank String customerId, @NotNull BigDecimal amount) {
    }

    record FraudDecision(String customerId, String decision, String reason) {
    }

    private final CustomerClient customerClient;

    public FraudController(CustomerClient customerClient) {
        this.customerClient = customerClient;
    }

    @PostMapping("/fraud/check")
    public FraudDecision check(@Valid @RequestBody FraudCheck request) {
        CustomerClient.CustomerStatus customer = customerClient.status(request.customerId());
        if (ACTIVE.equals(customer.status())) {
            return new FraudDecision(request.customerId(), "APPROVE", null);
        }
        return new FraudDecision(request.customerId(), "REJECT", "CUSTOMER_" + customer.status());
    }

    @ExceptionHandler(FeignException.NotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(FeignException.NotFound e) {
        return Map.of("message", "Müşteri bulunamadı");
    }
}
