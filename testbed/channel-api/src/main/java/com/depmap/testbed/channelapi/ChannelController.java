package com.depmap.testbed.channelapi;

import feign.FeignException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Kanal uçları: müşteri sorgusu (#1, zincirde #8) ve bakiye sorgusu (#2, zincirde #7). */
@RestController
public class ChannelController {

    private final CustomerClient customerClient;
    private final AccountClient accountClient;

    public ChannelController(CustomerClient customerClient, AccountClient accountClient) {
        this.customerClient = customerClient;
        this.accountClient = accountClient;
    }

    @GetMapping("/api/customers/{id}")
    public Map<String, Object> customer(@PathVariable("id") String id) {
        return customerClient.customer(id);
    }

    @GetMapping("/api/accounts/{id}/balance")
    public Map<String, Object> balance(@PathVariable("id") String id) {
        return accountClient.balance(id);
    }

    // Arka servisin 404'ü kanala 500 olarak sızmasın; diğer hatalar (chaos dahil) 500 kalır ki S7'de görünsün.
    @ExceptionHandler(FeignException.NotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(FeignException.NotFound e) {
        return Map.of("message", "Kayıt bulunamadı");
    }
}
