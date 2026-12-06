package com.depmap.testbed.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AccountController {

    private static final String CURRENCY = "TRY";

    record Account(String id, String customerId, BigDecimal balance) {
    }

    record AccountBalance(String accountId, String customerId, BigDecimal balance, String currency,
            String ownerStatus) {
    }

    record AccountSummary(String customerId, int accountCount, BigDecimal totalBalance, String currency) {
    }

    // In-memory veri: amaç iş mantığı değil, servisler arası çağrının trace'te görünmesi.
    private static final Map<String, Account> ACCOUNTS = Map.of(
            "A1", new Account("A1", "C1", new BigDecimal("15000.00")),
            "A2", new Account("A2", "C1", new BigDecimal("2500.50")),
            "A3", new Account("A3", "C2", new BigDecimal("780.00")),
            "A4", new Account("A4", "C3", new BigDecimal("0.00")));

    private final CustomerClient customerClient;

    public AccountController(CustomerClient customerClient) {
        this.customerClient = customerClient;
    }

    /** Bakiye ile birlikte hesap sahibinin durumunu döner; customer'ı çağırır (#7). */
    @GetMapping("/accounts/{id}/balance")
    public AccountBalance balance(@PathVariable("id") String id) {
        Account account = ACCOUNTS.get(id);
        if (account == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hesap bulunamadı: " + id);
        }
        CustomerClient.CustomerStatus owner = customerClient.status(account.customerId());
        return new AccountBalance(account.id(), account.customerId(), account.balance(), CURRENCY, owner.status());
    }

    /** Başka servisi çağırmaz; customer → account (#8) bu uca gelir ve zincir burada biter. */
    @GetMapping("/accounts/summary")
    public AccountSummary summary(@RequestParam("customerId") String customerId) {
        List<Account> owned = ACCOUNTS.values().stream()
                .filter(account -> account.customerId().equals(customerId))
                .toList();
        BigDecimal total = owned.stream().map(Account::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new AccountSummary(customerId, owned.size(), total, CURRENCY);
    }
}
