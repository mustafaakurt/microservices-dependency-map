package com.depmap.testbed.transfer;

import java.math.BigDecimal;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Ground truth #9 (S3, gizli bağımlılık): yalnızca eşik üstü transferde çağrılır. Yük üreteci bu yolu
 * tetiklemediği için kenar normalde yalnızca STATIC kaynaktan bulunur. Adres application.yml'dedir.
 */
@FeignClient(name = "notification", url = "${clients.notification.url}")
public interface NotificationClient {

    @PostMapping("/notifications")
    void notify(@RequestBody HighAmountAlert alert);

    record HighAmountAlert(String type, String transferId, String customerId, BigDecimal amount) {
    }
}
