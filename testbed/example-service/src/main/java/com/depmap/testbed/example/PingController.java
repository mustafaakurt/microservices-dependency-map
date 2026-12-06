package com.depmap.testbed.example;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chaos'un etkisini gözlemek için tek iş ucu. */
@RestController
public class PingController {

    private final String serviceName;

    public PingController(@Value("${spring.application.name}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping("/api/ping")
    public Map<String, String> ping() {
        return Map.of("service", serviceName, "status", "ok");
    }
}
