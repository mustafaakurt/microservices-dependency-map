package com.depmap.api;

import com.depmap.api.dto.CriticalityRow;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kritiklik sıralaması. */
@RestController
@RequestMapping("/api/v1")
public class CriticalityController {

    private final AnalysisService analysis;

    public CriticalityController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    @GetMapping("/criticality")
    public List<CriticalityRow> criticality() {
        return analysis.criticality();
    }
}
