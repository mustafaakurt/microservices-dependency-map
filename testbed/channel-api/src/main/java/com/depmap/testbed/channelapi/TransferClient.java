package com.depmap.testbed.channelapi;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Ground truth #3: channel-api → transfer. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "transfer", url = "${clients.transfer.url}")
public interface TransferClient {

    // Kanal isteği ve yanıtı olduğu gibi iletir; alanları transfer servisi belirler.
    @PostMapping("/transfers")
    Map<String, Object> transfer(@RequestBody Map<String, Object> request);
}
