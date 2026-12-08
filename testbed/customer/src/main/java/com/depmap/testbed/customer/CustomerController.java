package com.depmap.testbed.customer;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class CustomerController {

    record Customer(String id, String name, String status) {
    }

    record CustomerDetail(String id, String name, String status, AccountClient.AccountSummary accounts) {
    }

    record CustomerStatus(String id, String status) {
    }

    // In-memory veri: amaç iş mantığı değil, servisler arası çağrının trace'te görünmesi.
    private static final Map<String, Customer> CUSTOMERS = Map.of(
            "C1", new Customer("C1", "Demo Müşteri 1", "ACTIVE"),
            "C2", new Customer("C2", "Demo Müşteri 2", "ACTIVE"),
            "C3", new Customer("C3", "Demo Müşteri 3", "BLOCKED"));

    private final AccountClient accountClient;

    public CustomerController(AccountClient accountClient) {
        this.accountClient = accountClient;
    }

    /** Müşteri hesap özeti ile birlikte döner; account'u çağırır (#8). */
    @GetMapping("/customers/{id}")
    public CustomerDetail customer(@PathVariable("id") String id) {
        Customer customer = find(id);
        return new CustomerDetail(customer.id(), customer.name(), customer.status(), accountClient.summary(id));
    }

    /** Başka servisi çağırmaz; account → customer (#7) bu uca gelir ve zincir burada biter. */
    @GetMapping("/customers/{id}/status")
    public CustomerStatus status(@PathVariable("id") String id) {
        Customer customer = find(id);
        return new CustomerStatus(customer.id(), customer.status());
    }

    private static Customer find(String id) {
        Customer customer = CUSTOMERS.get(id);
        if (customer == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Müşteri bulunamadı: " + id);
        }
        return customer;
    }
}
