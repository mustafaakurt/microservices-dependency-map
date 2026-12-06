package com.depmap.testbed.common.chaos;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Yalnızca demo profilinde oluşturulur (bkz. {@link ChaosAutoConfiguration}); diğer profillerde uç 404 döner.
 * Sınıf üzerindeki profil, bir servisin paket taraması bu sınıfı yakalarsa da demo dışında açılmasını engeller.
 */
@Profile("demo")
@RestController
@RequestMapping("/admin/chaos")
public class ChaosController {

    private final ChaosSettings settings;

    public ChaosController(ChaosSettings settings) {
        this.settings = settings;
    }

    /** Ayarı değiştirir; sıfırlamak için iki alan da 0 gönderilir. */
    @PostMapping
    public ChaosSettings.Snapshot update(@Valid @RequestBody ChaosRequest request) {
        return settings.update(request.latencyMs(), request.errorRatePercent());
    }
}
