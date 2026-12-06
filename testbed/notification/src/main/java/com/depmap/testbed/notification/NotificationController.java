package com.depmap.testbed.notification;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Ground truth #9'un (S3) hedefi: transfer yalnızca eşik üstü tutarda bu ucu senkron çağırır. */
@RestController
public class NotificationController {

    private static final Logger log = LoggerFactory.getLogger(NotificationController.class);

    record Alert(@NotBlank String type, @NotBlank String transferId, @NotBlank String customerId,
            @NotNull BigDecimal amount) {
    }

    @PostMapping("/notifications")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void notify(@Valid @RequestBody Alert alert) {
        log.info("Bildirim gönderildi: tür={} customerId={} transferId={} tutar={}", alert.type(),
                alert.customerId(), alert.transferId(), alert.amount());
    }
}
