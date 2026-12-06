package com.depmap.testbed.channelapi;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Ground truth #2: channel-api → account. Adres application.yml'dedir; statik tarayıcı
 * name ve url anahtarını buradan, değerini yml'den okur.
 */
@FeignClient(name = "account", url = "${clients.account.url}")
public interface AccountClient {

    // Kanal yanıtı olduğu gibi iletir; alanları account servisi belirler.
    @GetMapping("/accounts/{id}/balance")
    Map<String, Object> balance(@PathVariable("id") String id);
}
