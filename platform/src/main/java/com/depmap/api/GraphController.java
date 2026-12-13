package com.depmap.api;

import com.depmap.api.dto.CycleView;
import com.depmap.api.dto.GraphResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Harita ve döngüler. */
@RestController
@RequestMapping("/api/v1")
public class GraphController {

    private final AnalysisService analysis;

    public GraphController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    // Varsayılanlar ve aralık denetimi AnalysisService'te: hata, sözleşmedeki INVALID_PARAMETER biçiminde dönsün.
    @GetMapping("/graph")
    public GraphResponse graph(@RequestParam(required = false) String view,
            @RequestParam(required = false) Integer minConfidence,
            @RequestParam(required = false) Boolean includeExternal) {
        return analysis.graph(view, minConfidence, includeExternal);
    }

    @GetMapping("/cycles")
    public List<CycleView> cycles() {
        return analysis.cycles();
    }
}
