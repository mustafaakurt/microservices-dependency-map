package com.depmap.testbed.channelapi;

import feign.FeignException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kanal uçları: müşteri sorgusu (#1, zincirde #8), bakiye sorgusu (#2, zincirde #7) ve transfer
 * başlatma (#3, zincirde #4, #5, #6 ve eşik üstünde #9).
 */
@RestController
public class ChannelController {

    private final CustomerClient customerClient;
    private final AccountClient accountClient;
    private final TransferClient transferClient;

    public ChannelController(CustomerClient customerClient, AccountClient accountClient,
            TransferClient transferClient) {
        this.customerClient = customerClient;
        this.accountClient = accountClient;
        this.transferClient = transferClient;
    }

    @GetMapping("/api/customers/{id}")
    public Map<String, Object> customer(@PathVariable("id") String id) {
        return customerClient.customer(id);
    }

    @GetMapping("/api/accounts/{id}/balance")
    public Map<String, Object> balance(@PathVariable("id") String id) {
        return accountClient.balance(id);
    }

    @PostMapping("/api/transfers")
    public Map<String, Object> transfer(@RequestBody Map<String, Object> request) {
        return transferClient.transfer(request);
    }

    // Arka servisin 404'ü kanala 500 olarak sızmasın; diğer hatalar (chaos dahil) 500 kalır ki S7'de görünsün.
    @ExceptionHandler(FeignException.NotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(FeignException.NotFound e) {
        return Map.of("message", "Kayıt bulunamadı");
    }

    // İş kuralı reddi (fraud, yetersiz bakiye) ve geçersiz istek kanala aynı durum ve gövdeyle iletilir.
    @ExceptionHandler({FeignException.UnprocessableEntity.class, FeignException.BadRequest.class})
    public ResponseEntity<String> clientError(FeignException e) {
        return ResponseEntity.status(e.status()).contentType(MediaType.APPLICATION_JSON).body(e.contentUTF8());
    }
}
