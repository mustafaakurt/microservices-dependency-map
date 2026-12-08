package com.depmap.testbed.transfer;

import feign.FeignException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Transfer akışı: fraud kontrolü (#5), bakiye sorgusu (#4), eşik üstü tutarda bildirim (#9), tamamlanınca
 * transfer.completed olayı (#10).
 * Bakiye gerçekte değiştirilmez; amaç iş mantığı değil, servisler arası çağrının trace'te görünmesi.
 */
@RestController
public class TransferController {

    private static final Logger log = LoggerFactory.getLogger(TransferController.class);
    private static final String APPROVE = "APPROVE";
    private static final String NOTIFICATION_SERVICE = "notification";

    record TransferRequest(@NotBlank String customerId, @NotBlank String fromAccountId,
            @NotBlank String toAccountId, @NotNull @Positive BigDecimal amount) {
    }

    record TransferResult(String transferId, String status, String fromAccountId, String toAccountId,
            BigDecimal amount, String currency, boolean highAmount) {
    }

    record TransferRejection(String status, String reason) {
    }

    private final FraudClient fraudClient;
    private final AccountClient accountClient;
    private final NotificationClient notificationClient;
    private final BigDecimal notificationThreshold;
    private final TransferCompletedPublisher completedPublisher;

    public TransferController(FraudClient fraudClient, AccountClient accountClient,
            NotificationClient notificationClient, TransferCompletedPublisher completedPublisher,
            @Value("${transfer.notification-threshold}") BigDecimal notificationThreshold) {
        this.fraudClient = fraudClient;
        this.accountClient = accountClient;
        this.notificationClient = notificationClient;
        this.notificationThreshold = notificationThreshold;
        this.completedPublisher = completedPublisher;
    }

    @PostMapping("/transfers")
    public ResponseEntity<?> transfer(@Valid @RequestBody TransferRequest request) {
        FraudClient.FraudDecision decision = fraudClient.check(
                new FraudClient.FraudCheck(request.customerId(), request.amount()));
        if (!APPROVE.equals(decision.decision())) {
            return ResponseEntity.unprocessableEntity().body(new TransferRejection("REJECTED", decision.reason()));
        }

        // Bakiye yetersizliği bilerek reddedilmez: account'taki demo bakiyeleri 50.000 TL'nin altında; ret olsaydı
        // S3'ün yüksek tutarlı transferi notification'a hiç ulaşamazdı. Çağrının amacı #4'ün trace'te görünmesi.
        AccountClient.AccountBalance from = accountClient.balance(request.fromAccountId());

        String transferId = UUID.randomUUID().toString();
        // "Üzeri" kuralı: eşiğe eşit tutar bildirim üretmez (Test Ortamı S3).
        boolean highAmount = request.amount().compareTo(notificationThreshold) > 0;
        if (highAmount) {
            notifyHighAmount(transferId, request);
        }
        completedPublisher.publish(new TransferCompletedPublisher.TransferCompleted(transferId,
                request.customerId(), request.fromAccountId(), request.toAccountId(), request.amount(),
                from.currency(), Instant.now()));
        return ResponseEntity.ok(new TransferResult(transferId, "COMPLETED", request.fromAccountId(),
                request.toAccountId(), request.amount(), from.currency(), highAmount));
    }

    // Bildirim transferin parçası değil, yan etkisidir; başarısızlığı transferi bozmamalı ama görünür olmalı.
    private void notifyHighAmount(String transferId, TransferRequest request) {
        try {
            notificationClient.notify(new NotificationClient.HighAmountAlert(
                    "HIGH_AMOUNT_TRANSFER", transferId, request.customerId(), request.amount()));
        } catch (FeignException e) {
            log.warn("Bildirim çağrısı başarısız, transfer yine tamamlandı: hedefServis={} transferId={} hata={}",
                    NOTIFICATION_SERVICE, transferId, e.getMessage());
        }
    }

    @ExceptionHandler(FeignException.NotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(FeignException.NotFound e) {
        return Map.of("message", "Kayıt bulunamadı");
    }
}
