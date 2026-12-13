package com.depmap.api;

import com.depmap.api.dto.ImpactResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Etki analizi ucu: projenin ana ucu. */
@RestController
@RequestMapping("/api/v1")
public class ImpactController {

    private final AnalysisService analysis;

    public ImpactController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    // Zorunluluk ve aralık denetimi AnalysisService'te: hata, sözleşmedeki INVALID_PARAMETER biçiminde dönsün.
    @GetMapping("/impact")
    public ImpactResponse impact(@RequestParam(required = false) String service,
            @RequestParam(required = false) String endpoint, @RequestParam(required = false) Integer depth) {
        return analysis.impact(service, endpoint, depth);
    }
}
