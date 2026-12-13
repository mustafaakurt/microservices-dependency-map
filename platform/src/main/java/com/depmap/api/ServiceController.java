package com.depmap.api;

import com.depmap.api.dto.ServiceDetail;
import com.depmap.api.dto.ServiceSummary;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Servis listesi ve tek servis detayı. */
@RestController
@RequestMapping("/api/v1")
public class ServiceController {

    private final AnalysisService analysis;

    public ServiceController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    @GetMapping("/services")
    public List<ServiceSummary> services() {
        return analysis.services();
    }

    @GetMapping("/services/{name}")
    public ServiceDetail service(@PathVariable String name) {
        return analysis.service(name);
    }
}
