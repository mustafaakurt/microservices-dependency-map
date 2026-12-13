package com.depmap.api;

import com.depmap.api.dto.ConfigView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Geçerli analiz parametreleri (salt okunur); grafa bağlı değildir. */
@RestController
@RequestMapping("/api/v1")
public class ConfigController {

    private final ConfigView config;

    public ConfigController(ConfigView config) {
        this.config = config;
    }

    @GetMapping("/config")
    public ConfigView config() {
        return config;
    }
}
